package by.rowing.sanbaiteam.syncfeature.presentation.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import by.rowing.sanbaiteam.core.util.TimeUtils
import by.rowing.sanbaiteam.syncfeature.presentation.SyncActions
import by.rowing.sanbaiteam.syncfeature.presentation.SyncViewModel
import by.rowing.sanbaiteam.syncfeature.presentation.models.SyncUiState
import by.rowing.sanbaiteam.syncfeature.resources.Res
import by.rowing.sanbaiteam.syncfeature.resources.sync_account_section
import by.rowing.sanbaiteam.syncfeature.resources.sync_auth_login
import by.rowing.sanbaiteam.syncfeature.resources.sync_auth_register
import by.rowing.sanbaiteam.syncfeature.resources.sync_auth_section
import by.rowing.sanbaiteam.syncfeature.resources.sync_claim_local_action
import by.rowing.sanbaiteam.syncfeature.resources.sync_claim_local_confirm
import by.rowing.sanbaiteam.syncfeature.resources.sync_claim_local_later
import by.rowing.sanbaiteam.syncfeature.resources.sync_claim_local_message
import by.rowing.sanbaiteam.syncfeature.resources.sync_claim_local_pending
import by.rowing.sanbaiteam.syncfeature.resources.sync_claim_local_title
import by.rowing.sanbaiteam.syncfeature.resources.sync_copy_invite_code
import by.rowing.sanbaiteam.syncfeature.resources.sync_invite_code_empty
import by.rowing.sanbaiteam.syncfeature.resources.sync_invite_code_label
import by.rowing.sanbaiteam.syncfeature.resources.sync_link_trainer_action
import by.rowing.sanbaiteam.syncfeature.resources.sync_logged_in_as
import by.rowing.sanbaiteam.syncfeature.resources.sync_login_action
import by.rowing.sanbaiteam.syncfeature.resources.sync_logout_action
import by.rowing.sanbaiteam.syncfeature.resources.sync_logout_confirm
import by.rowing.sanbaiteam.syncfeature.resources.sync_logout_message
import by.rowing.sanbaiteam.syncfeature.resources.sync_logout_title
import by.rowing.sanbaiteam.syncfeature.resources.sync_password_label
import by.rowing.sanbaiteam.syncfeature.resources.sync_password_placeholder
import by.rowing.sanbaiteam.syncfeature.resources.sync_permanent_invite_hint
import by.rowing.sanbaiteam.syncfeature.resources.sync_register_action
import by.rowing.sanbaiteam.syncfeature.resources.sync_register_hint
import by.rowing.sanbaiteam.syncfeature.resources.sync_server_section
import by.rowing.sanbaiteam.syncfeature.resources.sync_server_url_label
import by.rowing.sanbaiteam.syncfeature.resources.sync_server_url_placeholder
import by.rowing.sanbaiteam.syncfeature.resources.sync_status_last_success
import by.rowing.sanbaiteam.syncfeature.resources.sync_status_never
import by.rowing.sanbaiteam.syncfeature.resources.sync_status_pending
import by.rowing.sanbaiteam.syncfeature.resources.sync_status_synced
import by.rowing.sanbaiteam.syncfeature.resources.sync_sync_action
import by.rowing.sanbaiteam.syncfeature.resources.sync_sync_section
import by.rowing.sanbaiteam.syncfeature.resources.sync_title
import by.rowing.sanbaiteam.syncfeature.resources.sync_trainer_code_label
import by.rowing.sanbaiteam.syncfeature.resources.sync_trainer_code_placeholder
import by.rowing.sanbaiteam.syncfeature.resources.sync_username_label
import by.rowing.sanbaiteam.syncfeature.resources.sync_username_placeholder
import by.rowing.sanbaiteam.uikit.component.DataCard
import by.rowing.sanbaiteam.uikit.component.SectionHeader
import by.rowing.sanbaiteam.uikit.component.TextField
import by.rowing.sanbaiteam.uikit.component.TopAppBar
import by.rowing.sanbaiteam.uikit.component.button.Button
import by.rowing.sanbaiteam.uikit.component.button.ButtonColors
import by.rowing.sanbaiteam.uikit.modifier.scaffoldContentInsets
import by.rowing.sanbaiteam.uikit.resources.uikit_cancel
import by.rowing.sanbaiteam.uikit.theme.Spacing
import by.rowing.sanbaiteam.uikit.theme.TypographyPalette
import org.jetbrains.compose.resources.stringResource
import by.rowing.sanbaiteam.uikit.resources.Res as UikitRes

@Composable
internal fun SyncScreen(viewModel: SyncViewModel) {
    SyncScreenContent(
        state = viewModel.state,
        actions = viewModel,
    )
}

@Composable
private fun SyncScreenContent(
    state: SyncUiState,
    actions: SyncActions,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(Res.string.sync_title),
                onNavIconClick = actions::navigateBack,
            )
        }
    ) { paddingValues ->
        if (state.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .scaffoldContentInsets(paddingValues),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator() }
        } else {
            SyncContent(
                modifier = Modifier
                    .fillMaxSize()
                    .scaffoldContentInsets(paddingValues),
                state = state,
                actions = actions,
            )
        }
    }
    if (state.showLogoutDialog) {
        LogoutDialog(actions = actions)
    }
    if (state.showClaimDialog) {
        ClaimLocalDataDialog(
            accountUsername = state.accountUsername,
            actions = actions,
        )
    }
}

@Composable
private fun SyncContent(
    modifier: Modifier,
    state: SyncUiState,
    actions: SyncActions,
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(Spacing.M),
        verticalArrangement = Arrangement.spacedBy(Spacing.M),
    ) {
        state.errorMessage?.let { error ->
            MessageCard(
                text = error.resolve(),
                isError = true,
                onDismiss = actions::onDismissError,
            )
        }
        state.notice?.let { notice ->
            MessageCard(
                text = notice.resolve(),
                isError = false,
                onDismiss = actions::onDismissNotice,
            )
        }
        ServerSection(
            state = state,
            actions = actions,
        )
        if (state.isLoggedIn) {
            AccountSection(
                state = state,
                actions = actions,
            )
            TrainerLinkSection(
                state = state,
                actions = actions,
            )
            SyncDataSection(
                state = state,
                actions = actions,
            )
        } else {
            AuthSection(
                state = state,
                actions = actions,
            )
        }
    }
}

@Composable
private fun MessageCard(
    text: String,
    isError: Boolean,
    onDismiss: () -> Unit,
) {
    DataCard(
        modifier = Modifier.fillMaxWidth(),
        verticalSpacing = Spacing.XS,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = text,
                style = TypographyPalette.Body2Regular,
                color = MaterialTheme.colorScheme.run { if (isError) error else onSurface },
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onDismiss) { Text(text = stringResource(UikitRes.string.uikit_cancel)) }
        }
    }
}

@Composable
private fun ServerSection(
    state: SyncUiState,
    actions: SyncActions,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.S)) {
        SectionHeader(title = stringResource(Res.string.sync_server_section))
        DataCard(
            modifier = Modifier.fillMaxWidth(),
            verticalSpacing = Spacing.S,
        ) {
            TextField(
                modifier = Modifier.fillMaxWidth(),
                value = state.serverUrl,
                onValueChange = actions::onServerUrlChange,
                label = stringResource(Res.string.sync_server_url_label),
                placeholder = stringResource(Res.string.sync_server_url_placeholder),
                enabled = !state.isLoggedIn && !state.isSubmitting,
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Done,
                ),
            )
        }
    }
}

@Composable
private fun AuthSection(
    state: SyncUiState,
    actions: SyncActions,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.S)) {
        SectionHeader(title = stringResource(Res.string.sync_auth_section))
        DataCard(
            modifier = Modifier.fillMaxWidth(),
            verticalSpacing = Spacing.S,
        ) {
            AuthModeSelector(
                isRegisterMode = state.isRegisterMode,
                onLoginClick = actions::onLoginModeClick,
                onRegisterClick = actions::onRegisterModeClick,
            )
            TextField(
                modifier = Modifier.fillMaxWidth(),
                value = state.usernameInput,
                onValueChange = actions::onUsernameChange,
                label = stringResource(Res.string.sync_username_label),
                placeholder = stringResource(Res.string.sync_username_placeholder),
                enabled = !state.isSubmitting,
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Ascii,
                    imeAction = ImeAction.Next,
                ),
            )
            TextField(
                modifier = Modifier.fillMaxWidth(),
                value = state.passwordInput,
                onValueChange = actions::onPasswordChange,
                label = stringResource(Res.string.sync_password_label),
                placeholder = stringResource(Res.string.sync_password_placeholder),
                enabled = !state.isSubmitting,
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done,
                ),
            )
            if (state.isRegisterMode) {
                Text(
                    text = stringResource(Res.string.sync_register_hint),
                    style = TypographyPalette.Body3Regular,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button(
                modifier = Modifier.fillMaxWidth(),
                text = stringResource(
                    if (state.isRegisterMode) Res.string.sync_register_action else Res.string.sync_login_action
                ),
                enabled = !state.isSubmitting,
                loading = state.isSubmitting,
                debounceClick = actions::onSubmitAuthClick,
            )
        }
    }
}

@Composable
private fun AuthModeSelector(
    isRegisterMode: Boolean,
    onLoginClick: () -> Unit,
    onRegisterClick: () -> Unit,
) {
    val options = listOf(false to Res.string.sync_auth_login, true to Res.string.sync_auth_register)
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (isRegister, titleRes) ->
            SegmentedButton(
                selected = isRegisterMode == isRegister,
                onClick = { if (isRegister) onRegisterClick() else onLoginClick() },
                shape = SegmentedButtonDefaults.itemShape(
                    index = index,
                    count = options.size,
                ),
                modifier = Modifier.weight(1f),
                label = {
                    Text(
                        text = stringResource(titleRes),
                        style = TypographyPalette.Body2Medium,
                    )
                },
            )
        }
    }
}

@Composable
private fun AccountSection(
    state: SyncUiState,
    actions: SyncActions,
) {
    val clipboard = LocalClipboardManager.current
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.S)) {
        SectionHeader(title = stringResource(Res.string.sync_account_section))
        DataCard(
            modifier = Modifier.fillMaxWidth(),
            verticalSpacing = Spacing.S,
        ) {
            Text(
                text = stringResource(Res.string.sync_logged_in_as, state.accountUsername),
                style = TypographyPalette.Body1Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(Res.string.sync_invite_code_label),
                style = TypographyPalette.Body2Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = state.inviteCode.ifBlank { stringResource(Res.string.sync_invite_code_empty) },
                style = TypographyPalette.H3,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(Res.string.sync_permanent_invite_hint),
                style = TypographyPalette.Body3Regular,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.inviteCode.isNotBlank()) {
                TextButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(state.inviteCode))
                        actions.onCopyInviteCodeClick()
                    }
                ) { Text(text = stringResource(Res.string.sync_copy_invite_code)) }
            }
            Button(
                modifier = Modifier.fillMaxWidth(),
                text = stringResource(Res.string.sync_logout_action),
                buttonColors = ButtonColors.secondary(
                    enabledText = MaterialTheme.colorScheme.onSurface,
                    enabledBorderColor = MaterialTheme.colorScheme.outline,
                ),
                debounceClick = actions::onLogoutClick,
            )
        }
    }
}

@Composable
private fun TrainerLinkSection(
    state: SyncUiState,
    actions: SyncActions,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.S)) {
        DataCard(
            modifier = Modifier.fillMaxWidth(),
            verticalSpacing = Spacing.S,
        ) {
            TextField(
                modifier = Modifier.fillMaxWidth(),
                value = state.trainerCodeInput,
                onValueChange = actions::onTrainerCodeChange,
                label = stringResource(Res.string.sync_trainer_code_label),
                placeholder = stringResource(Res.string.sync_trainer_code_placeholder),
                enabled = !state.isLinkingTrainer,
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Ascii,
                    imeAction = ImeAction.Done,
                ),
            )
            Button(
                modifier = Modifier.fillMaxWidth(),
                text = stringResource(Res.string.sync_link_trainer_action),
                enabled = !state.isLinkingTrainer && state.trainerCodeInput.isNotBlank(),
                loading = state.isLinkingTrainer,
                buttonColors = ButtonColors.secondary(
                    enabledText = MaterialTheme.colorScheme.onSurface,
                    enabledBorderColor = MaterialTheme.colorScheme.outline,
                ),
                debounceClick = actions::onLinkTrainerClick,
            )
        }
    }
}

@Composable
private fun SyncDataSection(
    state: SyncUiState,
    actions: SyncActions,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.S)) {
        SectionHeader(title = stringResource(Res.string.sync_sync_section))
        DataCard(
            modifier = Modifier.fillMaxWidth(),
            verticalSpacing = Spacing.S,
        ) {
            Text(
                text = if (state.pendingChanges > 0) {
                    stringResource(Res.string.sync_status_pending, state.pendingChanges)
                } else {
                    stringResource(Res.string.sync_status_synced)
                },
                style = TypographyPalette.Body1Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (state.unownedLocalCount > 0) {
                Text(
                    text = stringResource(Res.string.sync_claim_local_pending, state.unownedLocalCount),
                    style = TypographyPalette.Body2Regular,
                    color = MaterialTheme.colorScheme.error,
                )
                TextButton(onClick = actions::onClaimLocalActionClick) {
                    Text(text = stringResource(Res.string.sync_claim_local_action))
                }
            }
            Text(
                text = state.lastSyncMillis?.let { millis ->
                    stringResource(Res.string.sync_status_last_success, TimeUtils.formatDate(millis))
                } ?: stringResource(Res.string.sync_status_never),
                style = TypographyPalette.Body3Regular,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                modifier = Modifier.fillMaxWidth(),
                text = stringResource(Res.string.sync_sync_action),
                enabled = !state.isSyncing,
                loading = state.isSyncing,
                debounceClick = actions::onSyncClick,
            )
        }
    }
}

@Composable
private fun LogoutDialog(actions: SyncActions) {
    AlertDialog(
        onDismissRequest = actions::onLogoutDialogDismiss,
        title = { Text(text = stringResource(Res.string.sync_logout_title)) },
        text = { Text(text = stringResource(Res.string.sync_logout_message)) },
        confirmButton = {
            Button(
                text = stringResource(Res.string.sync_logout_confirm),
                buttonColors = ButtonColors.attention,
                debounceClick = actions::onLogoutDialogConfirm,
            )
        },
        dismissButton = {
            Button(
                text = stringResource(UikitRes.string.uikit_cancel),
                buttonColors = ButtonColors.text(),
                debounceClick = actions::onLogoutDialogDismiss,
            )
        },
    )
}

@Composable
private fun ClaimLocalDataDialog(
    accountUsername: String,
    actions: SyncActions,
) {
    AlertDialog(
        onDismissRequest = actions::onClaimLocalDialogDismiss,
        title = { Text(text = stringResource(Res.string.sync_claim_local_title)) },
        text = { Text(text = stringResource(Res.string.sync_claim_local_message, accountUsername)) },
        confirmButton = {
            Button(
                text = stringResource(Res.string.sync_claim_local_confirm),
                debounceClick = actions::onClaimLocalDialogConfirm,
            )
        },
        dismissButton = {
            Button(
                text = stringResource(Res.string.sync_claim_local_later),
                buttonColors = ButtonColors.text(),
                debounceClick = actions::onClaimLocalDialogDismiss,
            )
        },
    )
}