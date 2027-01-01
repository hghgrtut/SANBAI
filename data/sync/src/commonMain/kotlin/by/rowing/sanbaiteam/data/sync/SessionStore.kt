package by.rowing.sanbaiteam.data.sync

import by.rowing.sanbaiteam.core.data.local.sync.CurrentAccountProvider
import by.rowing.sanbaiteam.sync.api.auth.dto.MeDto
import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal data class SyncSession(
    val serverUrl: String,
    val token: String,
    val userId: String,
    val username: String,
    val inviteCode: String,
)

/** Хранит активную сессию: токен — в защищённом хранилище, остальное — в обычных настройках. */
internal class SessionStore(
    private val settings: Settings,
    private val secureCrypto: SecureCrypto,
) : CurrentAccountProvider {

    private val _session = MutableStateFlow(loadSession())
    val session: StateFlow<SyncSession?> = _session.asStateFlow()

    val serverUrl: String
        get() = _session.value?.serverUrl ?: settings.getStringOrNull(KEY_SERVER_URL).orEmpty()

    override val currentUserId: String?
        get() = _session.value?.userId

    override val userIdFlow: Flow<String?> = _session
        .map { session -> session?.userId }
        .distinctUntilChanged()

    fun saveServerUrl(url: String) {
        settings.putString(KEY_SERVER_URL, url)
        _session.value = _session.value?.copy(serverUrl = url)
    }

    fun saveSession(
        serverUrl: String,
        token: String,
        userId: String,
        username: String,
        inviteCode: String,
    ) {
        val encryptedToken = secureCrypto.encrypt(plainText = token)
        settings.putString(KEY_SERVER_URL, serverUrl)
        settings.putString(KEY_TOKEN, encryptedToken)
        settings.putString(KEY_USER_ID, userId)
        settings.putString(KEY_USERNAME, username)
        settings.putString(KEY_INVITE_CODE, inviteCode)
        _session.value = SyncSession(
            serverUrl = serverUrl,
            token = token,
            userId = userId,
            username = username,
            inviteCode = inviteCode,
        )
    }

    fun updateProfile(me: MeDto) {
        val current = _session.value ?: return
        settings.putString(KEY_USERNAME, me.username)
        settings.putString(KEY_INVITE_CODE, me.inviteCode)
        _session.value = current.copy(
            username = me.username,
            inviteCode = me.inviteCode,
        )
    }

    fun clearSession() {
        secureCrypto.clear()
        settings.remove(KEY_TOKEN)
        settings.remove(KEY_USER_ID)
        settings.remove(KEY_USERNAME)
        settings.remove(KEY_INVITE_CODE)
        _session.value = null
    }

    fun requireSession(): SyncSession = _session.value
        ?: throw SyncException(kind = SyncErrorKind.SESSION_MISSING)

    private fun loadSession(): SyncSession? {
        val serverUrl = settings.getStringOrNull(KEY_SERVER_URL)?.takeIf { it.isNotBlank() } ?: return null
        val encryptedToken = settings.getStringOrNull(KEY_TOKEN) ?: return null
        val token = secureCrypto.decrypt(encoded = encryptedToken) ?: return null
        val userId = settings.getStringOrNull(KEY_USER_ID) ?: return null
        val username = settings.getStringOrNull(KEY_USERNAME) ?: return null
        val inviteCode = settings.getStringOrNull(KEY_INVITE_CODE).orEmpty()
        return SyncSession(
            serverUrl = serverUrl,
            token = token,
            userId = userId,
            username = username,
            inviteCode = inviteCode,
        )
    }

    companion object {

        private const val KEY_SERVER_URL = "sync_server_url"
        private const val KEY_TOKEN = "sync_token_secure"
        private const val KEY_USER_ID = "sync_user_id"
        private const val KEY_USERNAME = "sync_username"
        private const val KEY_INVITE_CODE = "sync_invite_code"
    }
}
