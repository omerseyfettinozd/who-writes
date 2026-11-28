package io.whowrites.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.whowrites.PlatformHooks
import io.whowrites.model.ConnState
import io.whowrites.model.NotificationKind
import io.whowrites.model.QuietHours
import io.whowrites.model.Timing
import io.whowrites.shared.resources.Res
import io.whowrites.shared.resources.action_delete
import io.whowrites.shared.resources.settings_about_title
import io.whowrites.shared.resources.settings_autostart_android
import io.whowrites.shared.resources.settings_autostart_android_desc
import io.whowrites.shared.resources.settings_autostart_desktop
import io.whowrites.shared.resources.settings_background_desc
import io.whowrites.shared.resources.settings_background_title
import io.whowrites.shared.resources.settings_battery_disable
import io.whowrites.shared.resources.settings_battery_exempt
import io.whowrites.shared.resources.settings_battery_restricted
import io.whowrites.shared.resources.settings_battery_title
import io.whowrites.shared.resources.settings_connection_desc
import io.whowrites.shared.resources.settings_connection_title
import io.whowrites.shared.resources.settings_daemon_status
import io.whowrites.shared.resources.settings_daemon_unknown
import io.whowrites.shared.resources.settings_data_desc
import io.whowrites.shared.resources.settings_data_title
import io.whowrites.shared.resources.settings_delete_all
import io.whowrites.shared.resources.settings_delete_all_done
import io.whowrites.shared.resources.settings_delete_all_message
import io.whowrites.shared.resources.settings_delete_all_title
import io.whowrites.shared.resources.settings_export_csv
import io.whowrites.shared.resources.settings_export_json
import io.whowrites.shared.resources.settings_export_open_folder
import io.whowrites.shared.resources.settings_export_saved
import io.whowrites.shared.resources.settings_github
import io.whowrites.shared.resources.settings_logout
import io.whowrites.shared.resources.settings_logout_confirm_message
import io.whowrites.shared.resources.settings_logout_confirm_title
import io.whowrites.shared.resources.settings_notifications_desc
import io.whowrites.shared.resources.settings_notifications_title
import io.whowrites.shared.resources.settings_open_channels
import io.whowrites.shared.resources.settings_retention_days
import io.whowrites.shared.resources.settings_retention_label
import io.whowrites.shared.resources.settings_retention_unlimited
import io.whowrites.shared.resources.settings_sound_switch
import io.whowrites.shared.resources.settings_test_ghost
import io.whowrites.shared.resources.settings_test_sent
import io.whowrites.shared.resources.settings_test_typing
import io.whowrites.shared.resources.settings_title
import io.whowrites.shared.resources.settings_unofficial_notice
import io.whowrites.shared.resources.settings_version_app
import io.whowrites.shared.resources.settings_version_core
import io.whowrites.shared.resources.status_connecting
import io.whowrites.shared.resources.status_disconnected
import io.whowrites.shared.resources.status_listening
import io.whowrites.shared.resources.status_logged_out
import io.whowrites.ui.components.ConfirmActionDialog
import io.whowrites.ui.components.CoreErrorCard
import io.whowrites.ui.components.PrivacyGuideCard
import io.whowrites.ui.components.SettingsCard
import io.whowrites.ui.components.StatusPill
import io.whowrites.ui.components.SwitchRow
import io.whowrites.ui.components.WwDangerButton
import io.whowrites.ui.components.WwFilterChip
import io.whowrites.ui.components.WwSecondaryButton
import io.whowrites.ui.theme.AccentAmber
import io.whowrites.ui.theme.AccentCyan
import io.whowrites.ui.theme.AccentGreen
import io.whowrites.ui.theme.AccentRed
import io.whowrites.ui.theme.BgMain
import io.whowrites.ui.theme.Dimens
import io.whowrites.ui.theme.TextMuted
import io.whowrites.ui.theme.TextPrimary
import io.whowrites.util.fileFolderUri
import io.whowrites.util.maskPhone
import io.whowrites.viewmodel.RulesUiState
import io.whowrites.viewmodel.SettingsUiState
import org.jetbrains.compose.resources.stringResource

private const val GITHUB_URL = "https://github.com/omerseyfettinozd/who-writes"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    uiState: SettingsUiState,
    rulesState: RulesUiState,
    platform: PlatformHooks,
    screenPadding: Dp,
    settingsEnterToken: Int = 0,
    onSetDefaultDmMode: (String) -> Unit,
    onSetDefaultGroupMode: (String) -> Unit,
    onSetContactRulesApplyInGroups: (Boolean) -> Unit,
    onUpdateQuietHours: (QuietHours) -> Unit,
    onSetRateLimit: (Int) -> Unit,
    onSetNotifyAudio: (Boolean) -> Unit,
    onUpdateTiming: (Timing) -> Unit,
    onResetTimingDefaults: () -> Unit,
    onDeleteRule: (String) -> Unit,
    onRetryRules: () -> Unit,
    onLogout: () -> Unit,
    onSetSound: (Boolean) -> Unit,
    onSetAutostart: (Boolean) -> Unit,
    onSetRetentionDays: (Int) -> Unit,
    onSendTestNotification: (String) -> Unit,
    onExportData: (String) -> Unit,
    onDeleteAllHistory: () -> Unit,
    onClearFeedback: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Scroll to the top whenever the user explicitly enters the Settings tab, while preserving
    // scroll position across Android system-screen returns / Activity recreations.
    val listState = rememberLazyListState()
    var lastAppliedEnterToken by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(settingsEnterToken) {
        if (settingsEnterToken != lastAppliedEnterToken) {
            lastAppliedEnterToken = settingsEnterToken
            listState.scrollToItem(0)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    var resumeTick by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(uiState.exportResult) {
        val content = uiState.exportResult?.content ?: return@LaunchedEffect
        val ext = if (uiState.exportFormat == "csv") "csv" else "json"
        val mime = if (ext == "csv") "text/csv" else "text/plain"
        platform.shareText(
            fileName = "who-writes-export.$ext",
            mime = mime,
            content = content,
        )
        onClearFeedback()
    }

    var showLogoutDialog by remember { mutableStateOf(false) }
    var showDeleteAllDialog by remember { mutableStateOf(false) }

    val retentionOptions = listOf(30, 90, 180, 365, 0)

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .background(BgMain)
            .padding(horizontal = screenPadding),
        verticalArrangement = Arrangement.spacedBy(Dimens.Space12),
        contentPadding = PaddingValues(top = Dimens.Space16, bottom = Dimens.Space24),
    ) {
        item(key = "title") {
            Text(
                text = stringResource(Res.string.settings_title),
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary,
            )
        }

        if (uiState.error != null) {
            item(key = "error") {
                CoreErrorCard(message = uiState.error, onRetry = onRetry)
            }
        }
        if (rulesState.error != null) {
            item(key = "rules_error") {
                CoreErrorCard(message = rulesState.error, onRetry = onRetryRules)
            }
        }

        // 1. Notification rules (moved here from the removed "Kurallar" tab)
        item(key = "notification_rules") {
            NotificationRulesCard(
                uiState = rulesState,
                onSetDefaultDmMode = onSetDefaultDmMode,
                onSetDefaultGroupMode = onSetDefaultGroupMode,
                onSetContactRulesApplyInGroups = onSetContactRulesApplyInGroups,
                onUpdateQuietHours = onUpdateQuietHours,
                onSetRateLimit = onSetRateLimit,
                onSetNotifyAudio = onSetNotifyAudio,
                onUpdateTiming = onUpdateTiming,
                onResetTimingDefaults = onResetTimingDefaults,
            )
        }

        // 2. Custom rules
        item(key = "custom_rules") {
            CustomRulesCard(uiState = rulesState, onDeleteRule = onDeleteRule)
        }

        // 3. Connection card
        item(key = "connection") {
            val status = uiState.status
            val (pillText, pillColor) = when (status.conn) {
                ConnState.CONNECTED -> stringResource(Res.string.status_listening) to AccentGreen
                ConnState.CONNECTING, ConnState.PAIRING -> stringResource(Res.string.status_connecting) to AccentAmber
                ConnState.LOGGED_OUT, ConnState.UNPAIRED -> stringResource(Res.string.status_logged_out) to AccentRed
                else -> stringResource(Res.string.status_disconnected) to AccentRed
            }

            SettingsCard(
                title = stringResource(Res.string.settings_connection_title),
                description = stringResource(Res.string.settings_connection_desc),
                headerTrailing = {
                    StatusPill(text = pillText, color = pillColor)
                },
            ) {
                val me = status.me
                if (me != null) {
                    val accountLabel = buildString {
                        if (me.name.isNotBlank()) append(me.name)
                        if (me.phone.isNotBlank()) {
                            if (isNotEmpty()) append(" · ")
                            append(maskPhone(me.phone))
                        }
                    }
                    if (accountLabel.isNotBlank()) {
                        Text(
                            text = accountLabel,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = TextPrimary,
                        )
                        Spacer(modifier = Modifier.height(Dimens.Space10))
                    }
                }
                WwDangerButton(
                    text = stringResource(Res.string.settings_logout),
                    onClick = { showLogoutDialog = true },
                    enabled = !uiState.isLoggingOut,
                    icon = Icons.AutoMirrored.Rounded.Logout,
                )
            }
        }

        // 4. Privacy guide card
        item(key = "privacy") {
            PrivacyGuideCard(onOpenWhatsApp = platform::openWhatsApp)
        }

        // 5. Notifications card
        item(key = "notifications") {
            SettingsCard(
                title = stringResource(Res.string.settings_notifications_title),
                description = stringResource(Res.string.settings_notifications_desc),
            ) {
                SwitchRow(
                    title = stringResource(Res.string.settings_sound_switch),
                    checked = uiState.settings.sound,
                    onCheckedChange = onSetSound,
                )
                Spacer(modifier = Modifier.height(Dimens.Space8))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
                    verticalArrangement = Arrangement.spacedBy(Dimens.Space8),
                ) {
                    WwSecondaryButton(
                        text = stringResource(Res.string.settings_test_typing),
                        onClick = { onSendTestNotification(NotificationKind.TYPING) },
                        icon = Icons.Rounded.NotificationsActive,
                    )
                    WwSecondaryButton(
                        text = stringResource(Res.string.settings_test_ghost),
                        onClick = { onSendTestNotification(NotificationKind.GHOST) },
                        icon = Icons.Rounded.NotificationsActive,
                    )
                }
                if (uiState.testNotificationSent) {
                    Spacer(modifier = Modifier.height(Dimens.Space6))
                    Text(
                        text = stringResource(Res.string.settings_test_sent),
                        style = MaterialTheme.typography.bodySmall,
                        color = AccentGreen,
                    )
                }
                if (!platform.isDesktop) {
                    Spacer(modifier = Modifier.height(Dimens.Space10))
                    WwSecondaryButton(
                        text = stringResource(Res.string.settings_open_channels),
                        onClick = platform::openNotificationChannelSettings,
                        icon = Icons.Rounded.Tune,
                    )
                }
            }
        }

        // 5b. Background card
        item(key = "background") {
            SettingsCard(
                title = stringResource(Res.string.settings_background_title),
                description = stringResource(Res.string.settings_background_desc),
            ) {
                if (platform.isDesktop) {
                    SwitchRow(
                        title = stringResource(Res.string.settings_autostart_desktop),
                        checked = uiState.settings.autostart,
                        onCheckedChange = onSetAutostart,
                    )
                    Spacer(modifier = Modifier.height(Dimens.Space8))
                    val daemonText = platform.daemonInfo()
                        ?: stringResource(Res.string.settings_daemon_unknown)
                    Text(
                        text = stringResource(Res.string.settings_daemon_status, daemonText),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                } else {
                    val ignoring = remember(resumeTick) { platform.isIgnoringBatteryOptimizations() }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
                    ) {
                        Text(
                            text = stringResource(Res.string.settings_battery_title),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (ignoring != null) {
                            StatusPill(
                                text = stringResource(
                                    if (ignoring) {
                                        Res.string.settings_battery_exempt
                                    } else {
                                        Res.string.settings_battery_restricted
                                    },
                                ),
                                color = if (ignoring) AccentGreen else AccentRed,
                            )
                        }
                        if (ignoring != true) {
                            WwSecondaryButton(
                                text = stringResource(Res.string.settings_battery_disable),
                                onClick = platform::requestIgnoreBatteryOptimizations,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(Dimens.Space12))
                    Text(
                        text = stringResource(Res.string.settings_autostart_android_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                    Spacer(modifier = Modifier.height(Dimens.Space6))
                    WwSecondaryButton(
                        text = stringResource(Res.string.settings_autostart_android),
                        onClick = platform::openAutostartSettings,
                        icon = Icons.AutoMirrored.Rounded.OpenInNew,
                    )
                }
            }
        }

        // 6. Data card
        item(key = "data") {
            SettingsCard(
                title = stringResource(Res.string.settings_data_title),
                description = stringResource(Res.string.settings_data_desc),
            ) {
                Text(
                    text = stringResource(Res.string.settings_retention_label),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
                Spacer(modifier = Modifier.height(Dimens.Space6))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
                    verticalArrangement = Arrangement.spacedBy(Dimens.Space8),
                ) {
                    retentionOptions.forEach { days ->
                        val label = if (days == 0) {
                            stringResource(Res.string.settings_retention_unlimited)
                        } else {
                            stringResource(Res.string.settings_retention_days, days)
                        }
                        WwFilterChip(
                            label = label,
                            selected = uiState.settings.retentionDays == days,
                            onClick = { onSetRetentionDays(days) },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(Dimens.Space12))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
                    verticalArrangement = Arrangement.spacedBy(Dimens.Space8),
                ) {
                    WwSecondaryButton(
                        text = stringResource(Res.string.settings_export_json),
                        onClick = { onExportData("json") },
                        enabled = !uiState.isExporting,
                        icon = Icons.Rounded.Download,
                    )
                    WwSecondaryButton(
                        text = stringResource(Res.string.settings_export_csv),
                        onClick = { onExportData("csv") },
                        enabled = !uiState.isExporting,
                        icon = Icons.Rounded.Download,
                    )
                }

                uiState.exportResult?.path?.let { path ->
                    Spacer(modifier = Modifier.height(Dimens.Space8))
                    Text(
                        text = stringResource(Res.string.settings_export_saved, path),
                        style = MaterialTheme.typography.bodySmall,
                        color = AccentGreen,
                    )
                    Spacer(modifier = Modifier.height(Dimens.Space8))
                    WwSecondaryButton(
                        text = stringResource(Res.string.settings_export_open_folder),
                        onClick = { platform.openUrl(fileFolderUri(path)) },
                        icon = Icons.Rounded.FolderOpen,
                    )
                }

                uiState.deletedCount?.let { count ->
                    Spacer(modifier = Modifier.height(Dimens.Space8))
                    Text(
                        text = stringResource(Res.string.settings_delete_all_done, count),
                        style = MaterialTheme.typography.bodySmall,
                        color = AccentCyan,
                    )
                }

                Spacer(modifier = Modifier.height(Dimens.Space12))
                WwDangerButton(
                    text = stringResource(Res.string.settings_delete_all),
                    onClick = { showDeleteAllDialog = true },
                    enabled = !uiState.isDeleting,
                    icon = Icons.Rounded.DeleteForever,
                )
            }
        }

        // 7. About card
        item(key = "about") {
            SettingsCard(title = stringResource(Res.string.settings_about_title)) {
                Text(
                    text = stringResource(Res.string.settings_version_app, platform.appVersion),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                )
                Spacer(modifier = Modifier.height(Dimens.Space4))
                Text(
                    text = stringResource(
                        Res.string.settings_version_core,
                        uiState.status.version.ifBlank { "—" },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
                Spacer(modifier = Modifier.height(Dimens.Space10))
                Text(
                    text = stringResource(Res.string.settings_unofficial_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = AccentAmber,
                )
                Spacer(modifier = Modifier.height(Dimens.Space12))
                WwSecondaryButton(
                    text = stringResource(Res.string.settings_github),
                    onClick = { platform.openUrl(GITHUB_URL) },
                    icon = Icons.AutoMirrored.Rounded.OpenInNew,
                )
            }
        }
    }

    if (showLogoutDialog) {
        ConfirmActionDialog(
            title = stringResource(Res.string.settings_logout_confirm_title),
            message = stringResource(Res.string.settings_logout_confirm_message),
            confirmText = stringResource(Res.string.settings_logout),
            confirmColor = AccentRed,
            onConfirm = onLogout,
            onDismiss = { showLogoutDialog = false },
        )
    }

    if (showDeleteAllDialog) {
        ConfirmActionDialog(
            title = stringResource(Res.string.settings_delete_all_title),
            message = stringResource(Res.string.settings_delete_all_message),
            confirmText = stringResource(Res.string.action_delete),
            confirmColor = AccentRed,
            onConfirm = onDeleteAllHistory,
            onDismiss = { showDeleteAllDialog = false },
        )
    }
}
