package io.whowrites.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Snackbar
import androidx.compose.material3.TextButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import io.whowrites.shared.resources.settings_autostart_android
import io.whowrites.shared.resources.settings_autostart_desktop
import io.whowrites.shared.resources.settings_connection_desc
import io.whowrites.shared.resources.settings_connection_title
import io.whowrites.shared.resources.settings_custom_retention_note
import io.whowrites.shared.resources.settings_daemon_status
import io.whowrites.shared.resources.settings_daemon_unknown
import io.whowrites.shared.resources.settings_data_desc
import io.whowrites.shared.resources.settings_delete_all
import io.whowrites.shared.resources.settings_delete_all_done
import io.whowrites.shared.resources.settings_delete_all_message
import io.whowrites.shared.resources.settings_delete_all_title
import io.whowrites.shared.resources.settings_export_error
import io.whowrites.shared.resources.settings_export_open_folder
import io.whowrites.shared.resources.settings_export_row
import io.whowrites.shared.resources.settings_export_saved
import io.whowrites.shared.resources.settings_export_short_csv
import io.whowrites.shared.resources.settings_export_short_json
import io.whowrites.shared.resources.settings_github
import io.whowrites.shared.resources.settings_health_cell_autostart_android
import io.whowrites.shared.resources.settings_autostart_confirm_no
import io.whowrites.shared.resources.settings_autostart_confirm_yes
import io.whowrites.shared.resources.settings_autostart_confirm_message
import io.whowrites.shared.resources.settings_autostart_confirm_title
import io.whowrites.shared.resources.settings_health_cell_autostart_off
import io.whowrites.shared.resources.settings_health_cell_autostart_on
import io.whowrites.shared.resources.settings_health_cell_battery_ok
import io.whowrites.shared.resources.settings_health_cell_battery_warn
import io.whowrites.shared.resources.settings_health_cell_daemon_ok
import io.whowrites.shared.resources.settings_health_cell_daemon_warn
import io.whowrites.shared.resources.settings_health_cell_notify_silent
import io.whowrites.shared.resources.settings_health_cell_notify_sound
import io.whowrites.shared.resources.settings_health_cell_perm_ok
import io.whowrites.shared.resources.settings_health_cell_perm_warn
import io.whowrites.shared.resources.settings_health_cell_wa_ok
import io.whowrites.shared.resources.settings_health_cell_wa_warn
import io.whowrites.shared.resources.settings_health_error_title
import io.whowrites.shared.resources.settings_health_ok_title
import io.whowrites.shared.resources.settings_health_warn_title
import io.whowrites.shared.resources.settings_logout
import io.whowrites.shared.resources.settings_logout_confirm_message
import io.whowrites.shared.resources.settings_logout_confirm_title
import io.whowrites.shared.resources.settings_open_channels
import io.whowrites.shared.resources.settings_reconnect
import io.whowrites.shared.resources.settings_reconnecting
import io.whowrites.shared.resources.settings_retention_days
import io.whowrites.shared.resources.settings_retention_keep_label
import io.whowrites.shared.resources.settings_retention_unlimited_short
import io.whowrites.shared.resources.settings_section_about
import io.whowrites.shared.resources.settings_section_account
import io.whowrites.shared.resources.settings_section_custom_rules
import io.whowrites.shared.resources.settings_section_data
import io.whowrites.shared.resources.settings_section_privacy
import io.whowrites.shared.resources.settings_section_retention
import io.whowrites.shared.resources.settings_section_rules
import io.whowrites.shared.resources.settings_test_sent
import io.whowrites.shared.resources.settings_test_short_ghost
import io.whowrites.shared.resources.settings_test_short_typing
import io.whowrites.shared.resources.settings_test_title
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
import io.whowrites.ui.components.SectionHeader
import io.whowrites.ui.components.SegmentedSelector
import io.whowrites.ui.components.SettingsCard
import io.whowrites.ui.components.StatusPill
import io.whowrites.ui.components.SwitchRow
import io.whowrites.ui.components.WwCard
import io.whowrites.ui.components.WwDangerButton
import io.whowrites.ui.components.WwSecondaryButton
import io.whowrites.ui.theme.Dimens
import io.whowrites.ui.theme.DividerLine
import io.whowrites.ui.theme.ErrorRed
import io.whowrites.ui.components.localizedCoreError
import io.whowrites.ui.theme.EspressoText
import io.whowrites.ui.theme.KurabiyeContainer
import io.whowrites.ui.theme.OnPrimaryCream
import io.whowrites.ui.theme.HealthyCellBg
import io.whowrites.ui.theme.HealthyContainer
import io.whowrites.ui.theme.HealthyOnContainer
import io.whowrites.ui.theme.KahvePrimary
import io.whowrites.ui.theme.MutedText
import io.whowrites.ui.theme.SecondaryText
import io.whowrites.ui.theme.Shapes
import io.whowrites.ui.theme.SutBackground
import io.whowrites.ui.theme.TarcinContainer
import io.whowrites.ui.theme.TarcinDark
import io.whowrites.ui.theme.TarcinText
import io.whowrites.ui.theme.WwColors
import io.whowrites.util.fileFolderUri
import io.whowrites.util.maskPhone
import io.whowrites.util.normalizeDisplayText
import io.whowrites.viewmodel.RulesUiState
import io.whowrites.viewmodel.SettingsUiState
import org.jetbrains.compose.resources.stringResource

private const val GITHUB_URL = "https://github.com/omerseyfettinozd/who-writes"

private data class HealthCellSpec(
    val label: String,
    val healthy: Boolean,
    val onClick: (() -> Unit)?,
)

/**
 * Settings screen (`Ayarlar.dc.html` + DESIGN v2.2 §K3):
 * Health card with 2x2 status cells at top -> Notification rules -> Custom rules -> Privacy ->
 * Retention (7/30/180/Forever) -> Data -> Account -> About -> Outlined red "Delete all history".
 */
@Composable
fun SettingsScreen(
    uiState: SettingsUiState,
    rulesState: RulesUiState,
    platform: PlatformHooks,
    screenPadding: Dp,
    settingsEnterToken: Int = 0,
    dismissOverlaysToken: Int = 0,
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
    onReconnect: () -> Unit = onRetry,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }
    var autostartConfirmedState by remember {
        mutableStateOf(platform.getPreference(PREF_AUTOSTART_CONFIRMED) == "1")
    }
    var askAutostartConfirm by remember { mutableStateOf(false) }
    var lastAppliedEnterToken by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(settingsEnterToken) {
        if (settingsEnterToken != lastAppliedEnterToken) {
            lastAppliedEnterToken = settingsEnterToken
            listState.scrollToItem(0)
        }
    }

    var showLogoutDialog by remember { mutableStateOf(false) }
    var showDeleteAllDialog by remember { mutableStateOf(false) }

    LaunchedEffect(dismissOverlaysToken) {
        if (dismissOverlaysToken > 0) {
            showLogoutDialog = false
            showDeleteAllDialog = false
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

    val reconnectingMessage = stringResource(Res.string.settings_reconnecting)
    LaunchedEffect(uiState.reconnectTick) {
        if (uiState.reconnectTick > 0) {
            snackbarHostState.showSnackbar(reconnectingMessage)
        }
    }

    val exportErrorText = uiState.exportError?.let { stringResource(Res.string.settings_export_error, localizedCoreError(it).orEmpty()) }
    LaunchedEffect(uiState.exportResult, uiState.exportError) {
        val content = uiState.exportResult?.content
        if (content != null) {
            val ext = if (uiState.exportFormat == "csv") "csv" else "json"
            val mime = if (ext == "csv") "text/csv" else "text/plain"
            val shareErr = platform.shareText(
                fileName = "who-writes-export.$ext",
                mime = mime,
                content = content,
            )
            if (shareErr != null) {
                snackbarHostState.showSnackbar(shareErr)
            }
            onClearFeedback()
        } else if (exportErrorText != null) {
            snackbarHostState.showSnackbar(exportErrorText)
            onClearFeedback()
        }
    }

    val isEnglish = uiState.settings.language.equals("en", ignoreCase = true)
    val retentionOptions = listOf(7, 30, 180, 0)
    val retentionLabels = mapOf(
        7 to stringResource(Res.string.settings_retention_days, 7),
        30 to stringResource(Res.string.settings_retention_days, 30),
        180 to stringResource(Res.string.settings_retention_days, 180),
        0 to stringResource(Res.string.settings_retention_unlimited_short),
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(SutBackground),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = screenPadding),
            verticalArrangement = Arrangement.spacedBy(Dimens.Space10),
            contentPadding = PaddingValues(top = Dimens.Space20, bottom = Dimens.Space32),
        ) {
        item(key = "title") {
            Text(
                text = stringResource(Res.string.settings_title),
                style = MaterialTheme.typography.displaySmall,
                color = EspressoText,
                modifier = Modifier.padding(horizontal = Dimens.Space8, vertical = Dimens.Space4),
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

        // Top Health Status Card with 2x2 cells (`Ayarlar.dc.html` + §K3)
        item(key = "health_card") {
            val status = uiState.status
            val waConnected = status.conn == ConnState.CONNECTED
            val accountSummary = status.me?.let { me ->
                buildString {
                    if (me.name.isNotBlank()) append(normalizeDisplayText(me.name))
                    if (me.phone.isNotBlank()) {
                        if (isNotEmpty()) append(" · ")
                        append(maskPhone(me.phone))
                    }
                }
            }.orEmpty().ifBlank { stringResource(Res.string.settings_connection_desc) }

            val cells = if (platform.isDesktop) {
                val daemonRaw = remember(resumeTick, status.conn) { platform.daemonInfo() }
                val daemonOk = daemonRaw != null && !daemonRaw.startsWith("çalışmıyor", ignoreCase = true)
                val autostartOn = uiState.settings.autostart
                val soundOn = uiState.settings.sound
                listOf(
                    HealthCellSpec(
                        label = stringResource(
                            if (waConnected) Res.string.settings_health_cell_wa_ok else Res.string.settings_health_cell_wa_warn,
                        ),
                        healthy = waConnected,
                        onClick = if (waConnected) null else onRetry,
                    ),
                    HealthCellSpec(
                        label = stringResource(
                            if (daemonOk) Res.string.settings_health_cell_daemon_ok else Res.string.settings_health_cell_daemon_warn,
                        ),
                        healthy = daemonOk,
                        onClick = if (daemonOk) null else onRetry,
                    ),
                    HealthCellSpec(
                        label = stringResource(
                            if (autostartOn) Res.string.settings_health_cell_autostart_on else Res.string.settings_health_cell_autostart_off,
                        ),
                        healthy = autostartOn,
                        onClick = { onSetAutostart(!autostartOn) },
                    ),
                    HealthCellSpec(
                        label = stringResource(
                            if (soundOn) Res.string.settings_health_cell_notify_sound else Res.string.settings_health_cell_notify_silent,
                        ),
                        healthy = soundOn,
                        onClick = { onSetSound(!soundOn) },
                    ),
                )
            } else {
                val autostartConfirmed = autostartConfirmedState
                val permGranted = remember(resumeTick) { platform.hasNotificationPermission() != false }
                val batteryOk = remember(resumeTick) { platform.isIgnoringBatteryOptimizations() != false }
                listOf(
                    HealthCellSpec(
                        label = stringResource(
                            if (batteryOk) Res.string.settings_health_cell_battery_ok else Res.string.settings_health_cell_battery_warn,
                        ),
                        healthy = batteryOk,
                        onClick = if (batteryOk) null else platform::requestIgnoreBatteryOptimizations,
                    ),
                    HealthCellSpec(
                        label = stringResource(
                            if (waConnected) Res.string.settings_health_cell_wa_ok else Res.string.settings_health_cell_wa_warn,
                        ),
                        healthy = waConnected,
                        onClick = if (waConnected) null else onRetry,
                    ),
                    HealthCellSpec(
                        label = stringResource(
                            if (permGranted) Res.string.settings_health_cell_perm_ok else Res.string.settings_health_cell_perm_warn,
                        ),
                        healthy = permGranted,
                        onClick = if (permGranted) null else platform::requestNotificationPermission,
                    ),
                    // OEMs (Honor/Huawei/Xiaomi…) never report the autostart switch to apps,
                    // so the state is the user's own confirmation, asked once after visiting it.
                    HealthCellSpec(
                        label = stringResource(
                            if (autostartConfirmed) Res.string.settings_health_cell_autostart_on
                            else Res.string.settings_health_cell_autostart_android,
                        ),
                        healthy = autostartConfirmed,
                        onClick = {
                            platform.openAutostartSettings()
                            askAutostartConfirm = true
                        },
                    ),
                )
            }

            val criticalHealthy = if (platform.isDesktop) {
                waConnected && cells.getOrNull(1)?.healthy == true
            } else {
                waConnected && cells.getOrNull(0)?.healthy == true && cells.getOrNull(2)?.healthy == true
            }

            HealthStatusCard(
                title = when {
                    !waConnected -> stringResource(Res.string.settings_health_error_title)
                    criticalHealthy -> stringResource(Res.string.settings_health_ok_title)
                    else -> stringResource(Res.string.settings_health_warn_title)
                },
                subtitle = accountSummary,
                healthy = criticalHealthy,
                cells = cells,
            )
        }

        // 1. BİLDİRİM KURALLARI
        item(key = "section_rules") {
            SectionHeader(
                title = stringResource(Res.string.settings_section_rules),
                isEnglish = isEnglish,
            )
        }
        item(key = "notification_rules") {
            NotificationRulesCard(
                uiState = rulesState,
                sound = uiState.settings.sound,
                onSetSound = onSetSound,
                isEnglish = isEnglish,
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

        // 2. ÖZEL KURALLAR
        item(key = "section_custom_rules") {
            SectionHeader(
                title = stringResource(Res.string.settings_section_custom_rules),
                isEnglish = isEnglish,
            )
        }
        item(key = "custom_rules") {
            CustomRulesCard(uiState = rulesState, onDeleteRule = onDeleteRule)
        }

        // 3. GİZLİLİK
        item(key = "section_privacy") {
            SectionHeader(
                title = stringResource(Res.string.settings_section_privacy),
                isEnglish = isEnglish,
            )
        }
        item(key = "privacy") {
            PrivacyGuideCard(onOpenWhatsApp = platform::openWhatsApp)
        }

        // 4. SAKLAMA (7 gün / 30 gün / 180 gün / Süresiz)
        item(key = "section_retention") {
            SectionHeader(
                title = stringResource(Res.string.settings_section_retention),
                isEnglish = isEnglish,
            )
        }
        item(key = "retention") {
            WwCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(Res.string.settings_retention_keep_label),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = EspressoText,
                )
                Spacer(modifier = Modifier.height(Dimens.Space10))
                val currentDays = uiState.settings.retentionDays
                SegmentedSelector(
                    options = retentionOptions,
                    selected = currentDays.takeIf { it in retentionOptions },
                    labelOf = { retentionLabels[it] ?: it.toString() },
                    onSelect = onSetRetentionDays,
                )
                if (currentDays !in retentionOptions) {
                    Spacer(modifier = Modifier.height(Dimens.Space6))
                    Text(
                        text = stringResource(Res.string.settings_custom_retention_note, currentDays),
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedText,
                    )
                }
            }
        }

        // 5. VERİ (Dışa aktar JSON · CSV, Test bildirimi, Arka plan, Yeniden bağlan)
        item(key = "section_data") {
            SectionHeader(
                title = stringResource(Res.string.settings_section_data),
                isEnglish = isEnglish,
            )
        }
        item(key = "data") {
            WwCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = 0.dp,
            ) {
                // Export row + 2 full-width buttons
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Dimens.CardPadding, vertical = Dimens.Space12),
                    verticalArrangement = Arrangement.spacedBy(Dimens.Space10),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Dimens.Space12),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            tint = KahvePrimary,
                            modifier = Modifier.size(Dimens.IconSearch),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(Res.string.settings_export_row),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = EspressoText,
                            )
                            Text(
                                text = stringResource(Res.string.settings_data_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MutedText,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
                    ) {
                        WwSecondaryButton(
                            text = stringResource(Res.string.settings_export_short_json),
                            onClick = { onExportData("json") },
                            enabled = !uiState.isExporting,
                            icon = Icons.Rounded.Download,
                            modifier = Modifier.weight(1f),
                        )
                        WwSecondaryButton(
                            text = stringResource(Res.string.settings_export_short_csv),
                            onClick = { onExportData("csv") },
                            enabled = !uiState.isExporting,
                            icon = Icons.Rounded.Download,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    uiState.exportResult?.path?.let { path ->
                        Text(
                            text = stringResource(Res.string.settings_export_saved, path),
                            style = MaterialTheme.typography.bodySmall,
                            color = WwColors.SentFg,
                        )
                        WwSecondaryButton(
                            text = stringResource(Res.string.settings_export_open_folder),
                            onClick = { platform.openUrl(fileFolderUri(path)) },
                            icon = Icons.Rounded.FolderOpen,
                        )
                    }
                }

                HorizontalDivider(color = DividerLine, thickness = Dimens.BorderWidth, modifier = Modifier.padding(start = 48.dp))

                // Test notifications + 2 full-width buttons
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Dimens.CardPadding, vertical = Dimens.Space12),
                    verticalArrangement = Arrangement.spacedBy(Dimens.Space10),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Dimens.Space12),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsActive,
                            contentDescription = null,
                            tint = KahvePrimary,
                            modifier = Modifier.size(Dimens.IconSearch),
                        )
                        Text(
                            text = stringResource(Res.string.settings_test_title),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = EspressoText,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
                    ) {
                        WwSecondaryButton(
                            text = stringResource(Res.string.settings_test_short_typing),
                            onClick = { onSendTestNotification(NotificationKind.TYPING) },
                            icon = Icons.Rounded.NotificationsActive,
                            modifier = Modifier.weight(1f),
                        )
                        WwSecondaryButton(
                            text = stringResource(Res.string.settings_test_short_ghost),
                            onClick = { onSendTestNotification(NotificationKind.GHOST) },
                            icon = Icons.Rounded.NotificationsActive,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (uiState.testNotificationSent) {
                        Text(
                            text = stringResource(Res.string.settings_test_sent),
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                            color = WwColors.SentFg,
                        )
                    }
                }

                HorizontalDivider(color = DividerLine, thickness = Dimens.BorderWidth, modifier = Modifier.padding(start = 48.dp))

                if (platform.isDesktop) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Dimens.CardPadding, vertical = Dimens.Space6),
                    ) {
                        SwitchRow(
                            title = stringResource(Res.string.settings_autostart_desktop),
                            checked = uiState.settings.autostart,
                            onCheckedChange = onSetAutostart,
                        )
                        val daemonText = platform.daemonInfo()
                            ?: stringResource(Res.string.settings_daemon_unknown)
                        Text(
                            text = stringResource(Res.string.settings_daemon_status, daemonText),
                            style = MaterialTheme.typography.bodySmall,
                            color = MutedText,
                            modifier = Modifier.padding(bottom = Dimens.Space8),
                        )
                    }
                } else {
                    ActionListRow(
                        icon = Icons.AutoMirrored.Rounded.OpenInNew,
                        label = stringResource(Res.string.settings_open_channels),
                        onClick = platform::openNotificationChannelSettings,
                    )
                    HorizontalDivider(color = DividerLine, thickness = Dimens.BorderWidth, modifier = Modifier.padding(start = 48.dp))
                    ActionListRow(
                        icon = Icons.AutoMirrored.Rounded.OpenInNew,
                        label = stringResource(Res.string.settings_autostart_android),
                        onClick = platform::openAutostartSettings,
                    )
                }

                HorizontalDivider(color = DividerLine, thickness = Dimens.BorderWidth, modifier = Modifier.padding(start = 48.dp))

                ActionListRow(
                    icon = Icons.Rounded.Refresh,
                    label = stringResource(Res.string.settings_reconnect),
                    onClick = onReconnect,
                )

                uiState.deletedCount?.let { count ->
                    HorizontalDivider(color = DividerLine, thickness = Dimens.BorderWidth, modifier = Modifier.padding(start = 48.dp))
                    Text(
                        text = stringResource(Res.string.settings_delete_all_done, count),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                        color = KahvePrimary,
                        modifier = Modifier.padding(Dimens.CardPadding),
                    )
                }
            }
        }

        // 6. HESAP
        item(key = "section_account") {
            SectionHeader(
                title = stringResource(Res.string.settings_section_account),
                isEnglish = isEnglish,
            )
        }
        item(key = "account") {
            val status = uiState.status
            val (pillText, pillFg, pillBg) = when (status.conn) {
                ConnState.CONNECTED -> Triple(
                    stringResource(Res.string.status_listening),
                    WwColors.ListeningFg,
                    WwColors.ListeningBg,
                )
                ConnState.CONNECTING, ConnState.PAIRING -> Triple(
                    stringResource(Res.string.status_connecting),
                    WwColors.ConnectingFg,
                    WwColors.ConnectingBg,
                )
                ConnState.LOGGED_OUT, ConnState.UNPAIRED -> Triple(
                    stringResource(Res.string.status_logged_out),
                    WwColors.ErrorFg,
                    WwColors.ErrorBg,
                )
                else -> Triple(
                    stringResource(Res.string.status_disconnected),
                    WwColors.ErrorFg,
                    WwColors.ErrorBg,
                )
            }

            SettingsCard(
                title = stringResource(Res.string.settings_connection_title),
                description = stringResource(Res.string.settings_connection_desc),
                headerTrailing = {
                    StatusPill(
                        text = pillText,
                        contentColor = pillFg,
                        containerColor = pillBg,
                    )
                },
            ) {
                val me = status.me
                if (me != null) {
                    val accountLabel = buildString {
                        if (me.name.isNotBlank()) append(normalizeDisplayText(me.name))
                        if (me.phone.isNotBlank()) {
                            if (isNotEmpty()) append(" · ")
                            append(maskPhone(me.phone))
                        }
                    }
                    if (accountLabel.isNotBlank()) {
                        Text(
                            text = accountLabel,
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                            color = EspressoText,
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

        // 7. HAKKINDA
        item(key = "section_about") {
            SectionHeader(
                title = stringResource(Res.string.settings_section_about),
                isEnglish = isEnglish,
            )
        }
        item(key = "about") {
            WwCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(Res.string.settings_version_app, platform.appVersion),
                    style = MaterialTheme.typography.bodyMedium,
                    color = EspressoText,
                )
                Spacer(modifier = Modifier.height(Dimens.Space4))
                Text(
                    text = stringResource(
                        Res.string.settings_version_core,
                        uiState.status.version.ifBlank { "—" },
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MutedText,
                )
                Spacer(modifier = Modifier.height(Dimens.Space10))
                Text(
                    text = stringResource(Res.string.settings_unofficial_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = SecondaryText,
                )
                Spacer(modifier = Modifier.height(Dimens.Space12))
                WwSecondaryButton(
                    text = stringResource(Res.string.settings_github),
                    onClick = { platform.openUrl(GITHUB_URL) },
                    icon = Icons.AutoMirrored.Rounded.OpenInNew,
                )
            }
        }

        // Bottom outlined red "Tüm geçmişi sil" (`Ayarlar.dc.html` lines 74-77)
        item(key = "delete_all_footer") {
            Spacer(modifier = Modifier.height(Dimens.Space4))
            WwDangerButton(
                text = stringResource(Res.string.settings_delete_all),
                onClick = { showDeleteAllDialog = true },
                enabled = !uiState.isDeleting,
                icon = Icons.Rounded.DeleteForever,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(Dimens.Space16),
        ) { data ->
            // Typography styles carry their own color, so set the message color
            // explicitly; otherwise it renders espresso-on-espresso.
            Snackbar(
                containerColor = EspressoText,
                contentColor = OnPrimaryCream,
                shape = RoundedCornerShape(Dimens.Space12),
            ) {
                Text(
                    text = data.visuals.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnPrimaryCream,
                )
            }
        }
    }

    if (askAutostartConfirm) {
        AlertDialog(
            onDismissRequest = { askAutostartConfirm = false },
            title = { Text(stringResource(Res.string.settings_autostart_confirm_title)) },
            text = { Text(stringResource(Res.string.settings_autostart_confirm_message)) },
            confirmButton = {
                TextButton(onClick = {
                    platform.setPreference(PREF_AUTOSTART_CONFIRMED, "1")
                    autostartConfirmedState = true
                    askAutostartConfirm = false
                }) { Text(stringResource(Res.string.settings_autostart_confirm_yes)) }
            },
            dismissButton = {
                TextButton(onClick = { askAutostartConfirm = false }) {
                    Text(stringResource(Res.string.settings_autostart_confirm_no))
                }
            },
        )
    }

    if (showLogoutDialog) {
        ConfirmActionDialog(
            title = stringResource(Res.string.settings_logout_confirm_title),
            message = stringResource(Res.string.settings_logout_confirm_message),
            confirmText = stringResource(Res.string.settings_logout),
            confirmColor = ErrorRed,
            onConfirm = onLogout,
            onDismiss = { showLogoutDialog = false },
        )
    }

    if (showDeleteAllDialog) {
        ConfirmActionDialog(
            title = stringResource(Res.string.settings_delete_all_title),
            message = stringResource(Res.string.settings_delete_all_message),
            confirmText = stringResource(Res.string.action_delete),
            confirmColor = ErrorRed,
            onConfirm = onDeleteAllHistory,
            onDismiss = { showDeleteAllDialog = false },
        )
    }
}

@Composable
private fun HealthStatusCard(
    title: String,
    subtitle: String,
    healthy: Boolean,
    cells: List<HealthCellSpec>,
) {
    WwCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.Space12),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(if (healthy) HealthyContainer else TarcinContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (healthy) Icons.Rounded.Shield else Icons.Rounded.Warning,
                    contentDescription = null,
                    tint = if (healthy) HealthyOnContainer else TarcinText,
                    modifier = Modifier.size(Dimens.IconNav),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp),
                    color = EspressoText,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(modifier = Modifier.height(Dimens.Space12))

        Column(verticalArrangement = Arrangement.spacedBy(Dimens.Space6)) {
            cells.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(Dimens.Space6),
                ) {
                    pair.forEach { cell ->
                        HealthStatusCell(
                            spec = cell,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                    }
                    if (pair.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun HealthStatusCell(
    spec: HealthCellSpec,
    modifier: Modifier = Modifier,
) {
    val bg: Color = if (spec.healthy) HealthyCellBg else TarcinContainer
    val fg: Color = if (spec.healthy) HealthyOnContainer else TarcinDark
    val icon: ImageVector = if (spec.healthy) Icons.Rounded.Check else Icons.Rounded.PriorityHigh

    Surface(
        modifier = modifier
            .heightIn(min = Dimens.MinTouchTarget)
            .clip(Shapes.HealthCell)
            .then(if (spec.onClick != null) Modifier.clickable(onClick = spec.onClick) else Modifier),
        color = bg,
        shape = Shapes.HealthCell,
        border = if (!spec.healthy) BorderStroke(Dimens.BorderWidth, TarcinText.copy(alpha = 0.25f)) else null,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Dimens.Space10, vertical = Dimens.Space8),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.Space6),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = spec.label,
                fontSize = 13.sp,
                lineHeight = 16.sp,
                fontWeight = if (spec.healthy) FontWeight.Bold else FontWeight.ExtraBold,
                color = fg,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ActionListRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = Dimens.CardPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Dimens.Space12),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = KahvePrimary,
            modifier = Modifier.size(Dimens.IconSearch),
        )
        Text(
            text = label,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = EspressoText,
            modifier = Modifier.weight(1f),
        )
    }
}

private const val PREF_AUTOSTART_CONFIRMED = "android_autostart_confirmed"
