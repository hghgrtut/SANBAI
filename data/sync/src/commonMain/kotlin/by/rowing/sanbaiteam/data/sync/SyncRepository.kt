package by.rowing.sanbaiteam.data.sync

import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic
import by.rowing.sanbaiteam.core.data.local.sync.SyncDao
import by.rowing.sanbaiteam.core.data.local.sync.SyncStateEntity
import by.rowing.sanbaiteam.core.util.nowInMillis
import by.rowing.sanbaiteam.sync.api.auth.dto.LoginRequest
import by.rowing.sanbaiteam.sync.api.auth.dto.MeDto
import by.rowing.sanbaiteam.sync.api.auth.dto.RegisterRequest
import by.rowing.sanbaiteam.sync.api.link.dto.LinkRequest
import by.rowing.sanbaiteam.training.data.trainingimport.TrainingImportStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@AllowDetektPublic
data class SyncState(
    val serverUrl: String = "",
    val isLoggedIn: Boolean = false,
    val username: String = "",
    val inviteCode: String = "",
    val isSyncing: Boolean = false,
    val pendingChanges: Int = 0,
    val unownedLocalCount: Int = 0,
    val lastSyncMillis: Long? = null,
    val lastError: SyncErrorKind? = null,
)

@AllowDetektPublic
class SyncRepository internal constructor(
    private val gateway: SyncGateway,
    private val sessionStore: SessionStore,
    private val syncDao: SyncDao,
    private val importStorage: TrainingImportStorage,
    private val engine: SyncEngine,
    private val signalBus: SyncSignalBus,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val syncMutex = Mutex()
    private val _state = MutableStateFlow(SyncState())
    val state: StateFlow<SyncState> = _state.asStateFlow()

    init {
        scope.launch {
            signalBus.signals.collectLatest {
                refreshStatus()
                if (sessionStore.session.value != null) {
                    delay(AUTO_SYNC_DEBOUNCE_MILLIS)
                    syncQuietly()
                }
            }
        }
        scope.launch { refreshStatus() }
    }

    suspend fun refreshStatus() {
        val session = sessionStore.session.value
        val pending = syncDao.countOutbox()
        val unowned = syncDao.countUnownedAthletes() + syncDao.countUnownedTrainings()
        val lastSyncMillis = if (session != null) {
            syncDao.getState(key = SyncEngine.lastSyncKey(
                serverUrl = session.serverUrl,
                userId = session.userId,
            ))
                ?.toLongOrNull()
        } else {
            null
        }
        _state.update { current ->
            current.copy(
                serverUrl = session?.serverUrl ?: sessionStore.serverUrl,
                isLoggedIn = session != null,
                username = session?.username.orEmpty(),
                inviteCode = session?.inviteCode.orEmpty(),
                pendingChanges = pending,
                unownedLocalCount = unowned,
                lastSyncMillis = lastSyncMillis,
            )
        }
    }

    suspend fun updateServerUrl(url: String) {
        val normalized = url.trim().trimEnd('/')
        sessionStore.saveServerUrl(url = normalized)
        refreshStatus()
    }

    suspend fun register(
        username: String,
        password: String,
    ) {
        val response = gateway.register(
            request = RegisterRequest(
                username = username.trim().lowercase(),
                password = password,
            )
        )
        saveAuthResponse(
            token = response.token,
            me = response.me,
        )
        refreshStatus()
    }

    suspend fun login(
        username: String,
        password: String,
    ) {
        val response = gateway.login(
            request = LoginRequest(
                username = username.trim().lowercase(),
                password = password,
            )
        )
        saveAuthResponse(
            token = response.token,
            me = response.me,
        )
        refreshStatus()
    }

    suspend fun linkTrainer(inviteCode: String): String {
        val session = sessionStore.requireSession()
        val normalizedCode = inviteCode.trim().uppercase().filter { symbol -> symbol.isLetterOrDigit() }
        val response = gateway.link(
            token = session.token,
            request = LinkRequest(inviteCode = normalizedCode),
        )
        refreshStatus()
        return response.trainerUsername
    }

    suspend fun logout() {
        // Ждём завершения текущей синхронизации, чтобы она не дописала данные старого аккаунта после очистки.
        syncMutex.withLock {
            val session = sessionStore.session.value
            if (session != null) {
                try {
                    gateway.logout(token = session.token)
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Throwable) {
                    // Выход локальный: даже если сервер недоступен, сессию и данные очищаем.
                }
            }
            sessionStore.clearSession()
            clearLocalData()
            _state.update { current -> current.copy(lastError = null) }
            refreshStatus()
        }
    }

    suspend fun claimUnownedLocalData() {
        val session = sessionStore.requireSession()
        syncDao.claimUnownedData(ownerAccountId = session.userId)
        refreshStatus()
    }

    suspend fun clearLocalData() {
        syncDao.getAllImportPaths().forEach { path ->
            runCatching { importStorage.deleteImportFile(relativePath = path) }
        }
        syncDao.clearAllAccountData()
    }

    suspend fun sync(): SyncErrorKind? {
        if (!syncMutex.tryLock()) return null
        var syncingStarted = false
        try {
            refreshStatus()
            val session = sessionStore.session.value
            if (session == null) {
                _state.update { current -> current.copy(lastError = SyncErrorKind.SESSION_MISSING) }
                return SyncErrorKind.SESSION_MISSING
            }
            val unowned = syncDao.countUnownedAthletes() + syncDao.countUnownedTrainings()
            if (unowned > 0) {
                _state.update { current ->
                    current.copy(
                        unownedLocalCount = unowned,
                        lastError = SyncErrorKind.LOCAL_DATA_UNCLAIMED,
                    )
                }
                return SyncErrorKind.LOCAL_DATA_UNCLAIMED
            }
            syncingStarted = true
            _state.update { current ->
                current.copy(
                    isSyncing = true,
                    lastError = null,
                )
            }
            val result = try {
                val syncError = engine.sync()
                syncDao.putState(
                    state = SyncStateEntity(
                        key = SyncEngine.lastSyncKey(
                            serverUrl = session.serverUrl,
                            userId = session.userId,
                        ),
                        value = nowInMillis().toString(),
                    )
                )
                syncError
            } catch (error: CancellationException) {
                throw error
            } catch (error: SyncException) {
                error.kind
            } catch (_: Throwable) {
                SyncErrorKind.UNKNOWN
            }
            _state.update { current ->
                current.copy(lastError = result)
            }
            refreshStatus()
            return result
        } finally {
            if (syncingStarted) {
                _state.update { current -> current.copy(isSyncing = false) }
            }
            syncMutex.unlock()
        }
    }

    suspend fun syncQuietly() {
        if (sessionStore.session.value == null) {
            refreshStatus()
            return
        }
        try {
            sync()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Throwable) {
            // Автосинхронизация не должна ронять приложение.
        }
    }

    private suspend fun saveAuthResponse(
        token: String,
        me: MeDto,
    ) {
        val serverUrl = sessionStore.serverUrl
        if (serverUrl.isBlank()) {
            throw SyncException(kind = SyncErrorKind.INVALID_REQUEST)
        }
        sessionStore.saveSession(
            serverUrl = serverUrl,
            token = token,
            userId = me.userId,
            username = me.username,
            inviteCode = me.inviteCode,
        )
        _state.update { current -> current.copy(lastError = null) }
    }

    companion object {

        private const val AUTO_SYNC_DEBOUNCE_MILLIS = 1_500L
    }
}
