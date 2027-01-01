package by.rowing.sanbaiteam.syncfeature.presentation

import by.rowing.sanbaiteam.core.presentation.compose.NavigateBackAware

internal interface SyncActions : NavigateBackAware {

    fun onServerUrlChange(value: String)

    fun onUsernameChange(value: String)

    fun onPasswordChange(value: String)

    fun onLoginModeClick()

    fun onRegisterModeClick()

    fun onSubmitAuthClick()

    fun onTrainerCodeChange(value: String)

    fun onLinkTrainerClick()

    fun onCopyInviteCodeClick()

    fun onSyncClick()

    fun onClaimLocalActionClick()

    fun onClaimLocalDialogConfirm()

    fun onClaimLocalDialogDismiss()

    fun onLogoutClick()

    fun onLogoutDialogDismiss()

    fun onLogoutDialogConfirm()

    fun onDismissError()

    fun onDismissNotice()

    companion object {

        fun empty(): SyncActions = object : SyncActions, NavigateBackAware by NavigateBackAware.empty() {

            override fun onServerUrlChange(value: String) {}
            override fun onUsernameChange(value: String) {}
            override fun onPasswordChange(value: String) {}
            override fun onLoginModeClick() {}
            override fun onRegisterModeClick() {}
            override fun onSubmitAuthClick() {}
            override fun onTrainerCodeChange(value: String) {}
            override fun onLinkTrainerClick() {}
            override fun onCopyInviteCodeClick() {}
            override fun onSyncClick() {}
            override fun onClaimLocalActionClick() {}
            override fun onClaimLocalDialogConfirm() {}
            override fun onClaimLocalDialogDismiss() {}
            override fun onLogoutClick() {}
            override fun onLogoutDialogDismiss() {}
            override fun onLogoutDialogConfirm() {}
            override fun onDismissError() {}
            override fun onDismissNotice() {}
        }
    }
}