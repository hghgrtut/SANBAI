package by.rowing.sanbaiteam.syncfeature.presentation.models

import by.rowing.sanbaiteam.uikit.component.UiText

internal data class SyncUiState(
    val isLoading: Boolean = true,
    val serverUrl: String = "",
    val usernameInput: String = "",
    val passwordInput: String = "",
    val isRegisterMode: Boolean = false,
    val isLoggedIn: Boolean = false,
    val accountUsername: String = "",
    val inviteCode: String = "",
    val trainerCodeInput: String = "",
    val isSubmitting: Boolean = false,
    val isLinkingTrainer: Boolean = false,
    val isSyncing: Boolean = false,
    val pendingChanges: Int = 0,
    val unownedLocalCount: Int = 0,
    val lastSyncMillis: Long? = null,
    val showLogoutDialog: Boolean = false,
    val showClaimDialog: Boolean = false,
    val errorMessage: UiText? = null,
    val notice: UiText? = null,
)