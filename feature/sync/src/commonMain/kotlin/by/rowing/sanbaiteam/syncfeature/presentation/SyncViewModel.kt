package by.rowing.sanbaiteam.syncfeature.presentation

import androidx.lifecycle.viewModelScope
import by.rowing.sanbaiteam.core.presentation.compose.ComposeNavigator
import by.rowing.sanbaiteam.core.presentation.screen.base.ComposeBaseViewModel
import by.rowing.sanbaiteam.data.sync.SyncErrorKind
import by.rowing.sanbaiteam.data.sync.SyncException
import by.rowing.sanbaiteam.data.sync.SyncRepository
import by.rowing.sanbaiteam.syncfeature.presentation.models.SyncUiState
import by.rowing.sanbaiteam.syncfeature.resources.Res
import by.rowing.sanbaiteam.syncfeature.resources.sync_invite_code_copied
import by.rowing.sanbaiteam.syncfeature.resources.sync_password_error
import by.rowing.sanbaiteam.syncfeature.resources.sync_server_url_error
import by.rowing.sanbaiteam.syncfeature.resources.sync_trainer_code_error
import by.rowing.sanbaiteam.syncfeature.resources.sync_trainer_linked
import by.rowing.sanbaiteam.syncfeature.resources.sync_username_error
import by.rowing.sanbaiteam.uikit.component.UiText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

internal class SyncViewModel(
    private val repository: SyncRepository,
    private val composeNavigator: ComposeNavigator,
) : ComposeBaseViewModel<SyncUiState>(initialState = SyncUiState()), SyncActions {

    init {
        viewModelScope.launch {
            repository.state.collectLatest { repoState ->
                changeState {
                    copy(
                        isLoading = false,
                        serverUrl = if (serverUrl.isBlank()) repoState.serverUrl else serverUrl,
                        isLoggedIn = repoState.isLoggedIn,
                        accountUsername = repoState.username,
                        inviteCode = repoState.inviteCode,
                        isSyncing = repoState.isSyncing,
                        pendingChanges = repoState.pendingChanges,
                        unownedLocalCount = repoState.unownedLocalCount,
                        lastSyncMillis = repoState.lastSyncMillis,
                        showClaimDialog = showClaimDialog && repoState.isLoggedIn && repoState.unownedLocalCount > 0,
                        errorMessage = when {
                            repoState.isSyncing -> null
                            errorMessage != null -> errorMessage
                            else -> repoState.lastError?.let(::mapError)
                        },
                        isSubmitting = !repoState.isLoggedIn && isSubmitting,
                    )
                }
            }
        }
        viewModelScope.launch {
            repository.refreshStatus()
            repository.syncQuietly()
        }
    }

    override fun navigateBack() {
        composeNavigator.navigateBack()
    }

    override fun onServerUrlChange(value: String) {
        changeState {
            copy(
                serverUrl = value,
                errorMessage = null,
            )
        }
    }

    override fun onUsernameChange(value: String) {
        changeState {
            copy(
                usernameInput = value,
                errorMessage = null,
            )
        }
    }

    override fun onPasswordChange(value: String) {
        changeState {
            copy(
                passwordInput = value,
                errorMessage = null,
            )
        }
    }

    override fun onLoginModeClick() {
        changeState {
            copy(
                isRegisterMode = false,
                errorMessage = null,
            )
        }
    }

    override fun onRegisterModeClick() {
        changeState {
            copy(
                isRegisterMode = true,
                errorMessage = null,
            )
        }
    }

    override fun onSubmitAuthClick() {
        if (state.isSubmitting) {
            return
        }
        val serverError = validateServerUrl(state.serverUrl)
        val usernameError = validateUsername(state.usernameInput)
        val passwordError = validatePassword(state.passwordInput)
        val error = serverError ?: usernameError ?: passwordError
        if (error != null) {
            changeState { copy(errorMessage = error) }
            return
        }
        val serverUrl = state.serverUrl.trim().trimEnd('/')
        val username = state.usernameInput.trim().lowercase()
        val password = state.passwordInput
        val isRegister = state.isRegisterMode
        changeState {
            copy(
                isSubmitting = true,
                errorMessage = null,
                notice = null,
            )
        }
        viewModelScope.launch {
            try {
                repository.updateServerUrl(url = serverUrl)
                if (isRegister) {
                    repository.register(
                        username = username,
                        password = password,
                    )
                } else {
                    repository.login(
                        username = username,
                        password = password,
                    )
                }
                val unowned = repository.state.value.unownedLocalCount
                changeState {
                    copy(
                        isSubmitting = false,
                        passwordInput = "",
                        showClaimDialog = unowned > 0,
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: SyncException) {
                changeState {
                    copy(
                        isSubmitting = false,
                        errorMessage = mapError(error.kind),
                    )
                }
            } catch (_: Throwable) {
                changeState {
                    copy(
                        isSubmitting = false,
                        errorMessage = mapError(SyncErrorKind.UNKNOWN),
                    )
                }
            }
        }
    }

    override fun onTrainerCodeChange(value: String) {
        val digits = value.uppercase().filter { it.isLetterOrDigit() }.take(MAX_INVITE_CODE_LENGTH)
        changeState {
            copy(
                trainerCodeInput = digits,
                errorMessage = null,
            )
        }
    }

    override fun onLinkTrainerClick() {
        if (state.isLinkingTrainer) return
        val code = state.trainerCodeInput.trim().ifEmpty {
            changeState { copy(errorMessage = UiText.of(Res.string.sync_trainer_code_error)) }
            return
        }
        changeState {
            copy(
                isLinkingTrainer = true,
                errorMessage = null,
                notice = null,
            )
        }
        viewModelScope.launch {
            try {
                val trainerUsername = repository.linkTrainer(inviteCode = code)
                changeState {
                    copy(
                        isLinkingTrainer = false,
                        trainerCodeInput = "",
                        notice = UiText.of(Res.string.sync_trainer_linked, trainerUsername),
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: SyncException) {
                changeState {
                    copy(
                        isLinkingTrainer = false,
                        errorMessage = mapError(error.kind),
                    )
                }
            } catch (_: Throwable) {
                changeState {
                    copy(
                        isLinkingTrainer = false,
                        errorMessage = mapError(SyncErrorKind.UNKNOWN),
                    )
                }
            }
        }
    }

    override fun onCopyInviteCodeClick() {
        if (state.inviteCode.isNotBlank()) {
            changeState { copy(notice = UiText.of(Res.string.sync_invite_code_copied)) }
        }
    }

    override fun onSyncClick() {
        if (!state.isSyncing) {
            viewModelScope.launch { runSync() }
        }
    }

    override fun onClaimLocalActionClick() {
        if (state.unownedLocalCount > 0) {
            changeState { copy(showClaimDialog = true) }
        }
    }

    override fun onClaimLocalDialogConfirm() {
        changeState {
            copy(
                showClaimDialog = false,
                errorMessage = null,
            )
        }
        viewModelScope.launch {
            try {
                repository.claimUnownedLocalData()
                runSync()
            } catch (error: CancellationException) {
                throw error
            } catch (error: SyncException) {
                changeState { copy(errorMessage = mapError(error.kind)) }
            } catch (_: Throwable) {
                changeState { copy(errorMessage = mapError(SyncErrorKind.UNKNOWN)) }
            }
        }
    }

    override fun onClaimLocalDialogDismiss() {
        changeState { copy(showClaimDialog = false) }
    }

    override fun onLogoutClick() {
        changeState {
            copy(
                showLogoutDialog = true,
                errorMessage = null,
                notice = null,
            )
        }
    }

    override fun onLogoutDialogDismiss() {
        changeState { copy(showLogoutDialog = false) }
    }

    override fun onLogoutDialogConfirm() {
        changeState {
            copy(
                showLogoutDialog = false,
                showClaimDialog = false,
            )
        }
        viewModelScope.launch {
            repository.logout()
            changeState {
                copy(
                    usernameInput = "",
                    passwordInput = "",
                    trainerCodeInput = "",
                    showClaimDialog = false,
                    errorMessage = null,
                    notice = null,
                )
            }
        }
    }

    override fun onDismissError() {
        changeState { copy(errorMessage = null) }
    }

    override fun onDismissNotice() {
        changeState { copy(notice = null) }
    }

    private suspend fun runSync() {
        changeState {
            copy(
                isSyncing = true,
                errorMessage = null,
                notice = null,
            )
        }
        val errorKind = repository.sync()
        val unowned = repository.state.value.unownedLocalCount
        changeState {
            copy(
                isSyncing = false,
                errorMessage = errorKind?.let(::mapError),
                showClaimDialog = unowned > 0 && isLoggedIn,
            )
        }
    }

    private fun validateServerUrl(value: String): UiText? {
        val trimmed = value.trim()
        val urlPrefixes = listOf("http://", "https://")
        return UiText.of(Res.string.sync_server_url_error).takeIf {
            urlPrefixes.all { !trimmed.startsWith(it) } || trimmed.apply {
                urlPrefixes.forEach { removePrefix(it) }
            }.isBlank()
        }
    }

    private fun validateUsername(value: String): UiText? = UiText.of(Res.string.sync_username_error)
        .takeIf { !USERNAME_REGEX.matches(value.trim().lowercase()) }

    private fun validatePassword(value: String): UiText? = UiText.of(Res.string.sync_password_error)
            .takeIf { value.encodeToByteArray().size !in MIN_PASSWORD_BYTES..MAX_PASSWORD_BYTES }

    private fun mapError(kind: SyncErrorKind): UiText = UiText.of(kind.errorResId)

    companion object {

        private val USERNAME_REGEX = Regex("^[a-z0-9_-]{3,32}$")
        private const val MIN_PASSWORD_BYTES = 8
        private const val MAX_PASSWORD_BYTES = 72
        private const val MAX_INVITE_CODE_LENGTH = 16
    }
}