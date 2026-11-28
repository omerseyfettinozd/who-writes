package io.whowrites.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.whowrites.PlatformHooks
import io.whowrites.shared.resources.Res
import io.whowrites.shared.resources.action_back
import io.whowrites.shared.resources.action_continue
import io.whowrites.shared.resources.action_copied
import io.whowrites.shared.resources.action_copy
import io.whowrites.shared.resources.app_name
import io.whowrites.shared.resources.logo
import io.whowrites.shared.resources.onboarding_code_get
import io.whowrites.shared.resources.onboarding_code_hint
import io.whowrites.shared.resources.onboarding_code_invalid_phone
import io.whowrites.shared.resources.onboarding_code_label
import io.whowrites.shared.resources.onboarding_code_steps
import io.whowrites.shared.resources.onboarding_code_title
import io.whowrites.shared.resources.onboarding_finish
import io.whowrites.shared.resources.onboarding_method_code
import io.whowrites.shared.resources.onboarding_method_code_desc
import io.whowrites.shared.resources.onboarding_method_qr
import io.whowrites.shared.resources.onboarding_method_qr_desc
import io.whowrites.shared.resources.onboarding_method_subtitle
import io.whowrites.shared.resources.onboarding_method_title
import io.whowrites.shared.resources.onboarding_perm_battery
import io.whowrites.shared.resources.onboarding_perm_notification
import io.whowrites.shared.resources.onboarding_permissions_subtitle
import io.whowrites.shared.resources.onboarding_permissions_title
import io.whowrites.shared.resources.onboarding_qr_loading
import io.whowrites.shared.resources.onboarding_qr_steps
import io.whowrites.shared.resources.onboarding_qr_title
import io.whowrites.shared.resources.onboarding_recommended
import io.whowrites.shared.resources.onboarding_start
import io.whowrites.shared.resources.onboarding_success_subtitle
import io.whowrites.shared.resources.onboarding_success_title
import io.whowrites.shared.resources.onboarding_tagline
import io.whowrites.shared.resources.onboarding_warning_body
import io.whowrites.shared.resources.onboarding_warning_title
import io.whowrites.shared.resources.settings_battery_exempt
import io.whowrites.shared.resources.settings_battery_restricted
import io.whowrites.ui.components.PrivacyGuideCard
import io.whowrites.ui.components.QrCodeView
import io.whowrites.ui.components.StatusPill
import io.whowrites.ui.components.WwCard
import io.whowrites.ui.components.WwPrimaryButton
import io.whowrites.ui.components.WwSecondaryButton
import io.whowrites.ui.theme.AccentAmber
import io.whowrites.ui.theme.AccentCyan
import io.whowrites.ui.theme.AccentGreen
import io.whowrites.ui.theme.AccentRed
import io.whowrites.ui.theme.BgInput
import io.whowrites.ui.theme.BgMain
import io.whowrites.ui.theme.BgSurfaceAlt
import io.whowrites.ui.theme.Dimens
import io.whowrites.ui.theme.PairCodeTextStyle
import io.whowrites.ui.theme.Shapes
import io.whowrites.ui.theme.StrokeSubtle
import io.whowrites.ui.theme.TextMuted
import io.whowrites.ui.theme.TextPrimary
import io.whowrites.viewmodel.OnboardingStep
import io.whowrites.viewmodel.OnboardingUiState
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun OnboardingScreen(
    uiState: OnboardingUiState,
    platform: PlatformHooks,
    onProceedFromWelcome: () -> Unit,
    onStartQr: () -> Unit,
    onSelectCode: () -> Unit,
    onPhoneChange: (String) -> Unit,
    onRequestCode: () -> Unit,
    onBackToMethod: () -> Unit,
    onProceedToPermissions: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(BgMain)
            .verticalScroll(rememberScrollState())
            .padding(Dimens.Space24),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = Dimens.OnboardingMaxWidth)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Dimens.Space16),
        ) {
            when (uiState.step) {
                OnboardingStep.WELCOME -> WelcomeStep(onStart = onProceedFromWelcome)
                OnboardingStep.METHOD -> MethodStep(
                    isDesktop = platform.isDesktop,
                    onSelectQr = onStartQr,
                    onSelectCode = onSelectCode,
                )
                OnboardingStep.QR -> QrStep(
                    qrCode = uiState.qrCode,
                    qrGeneration = uiState.qrGeneration,
                    isLoading = uiState.isLoading,
                    error = uiState.error,
                    onRetry = onStartQr,
                    onBack = onBackToMethod,
                )
                OnboardingStep.CODE -> CodeStep(
                    phoneInput = uiState.phoneInput,
                    pairCode = uiState.pairCode,
                    isLoading = uiState.isLoading,
                    phoneInvalid = uiState.phoneInvalid,
                    error = uiState.error,
                    onPhoneChange = onPhoneChange,
                    onRequestCode = onRequestCode,
                    onCopyCode = platform::copyToClipboard,
                    onBack = onBackToMethod,
                )
                OnboardingStep.SUCCESS_PRIVACY -> SuccessPrivacyStep(
                    isDesktop = platform.isDesktop,
                    onOpenWhatsApp = platform::openWhatsApp,
                    onNext = {
                        if (platform.isDesktop) onFinish() else onProceedToPermissions()
                    },
                )
                OnboardingStep.SUCCESS_PERMISSIONS -> PermissionsStep(
                    platform = platform,
                    onFinish = onFinish,
                )
            }
        }
    }
}

@Composable
private fun WelcomeStep(onStart: () -> Unit) {
    Image(
        painter = painterResource(Res.drawable.logo),
        contentDescription = stringResource(Res.string.app_name),
        modifier = Modifier.size(64.dp),
    )
    Text(
        text = stringResource(Res.string.app_name),
        style = MaterialTheme.typography.headlineSmall,
        color = TextPrimary,
    )
    Text(
        text = stringResource(Res.string.onboarding_tagline),
        style = MaterialTheme.typography.bodyMedium,
        color = TextMuted,
        textAlign = TextAlign.Center,
    )
    WwCard(
        modifier = Modifier.fillMaxWidth(),
        borderColor = AccentAmber.copy(alpha = 0.6f),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
        ) {
            Icon(
                imageVector = Icons.Rounded.Warning,
                contentDescription = null,
                tint = AccentAmber,
                modifier = Modifier.size(Dimens.IconInline),
            )
            Text(
                text = stringResource(Res.string.onboarding_warning_title),
                style = MaterialTheme.typography.titleMedium,
                color = AccentAmber,
            )
        }
        Spacer(modifier = Modifier.height(Dimens.Space8))
        Text(
            text = stringResource(Res.string.onboarding_warning_body),
            style = MaterialTheme.typography.bodySmall,
            color = TextPrimary,
        )
    }
    WwPrimaryButton(
        text = stringResource(Res.string.onboarding_start),
        onClick = onStart,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun MethodStep(
    isDesktop: Boolean,
    onSelectQr: () -> Unit,
    onSelectCode: () -> Unit,
) {
    Text(
        text = stringResource(Res.string.onboarding_method_title),
        style = MaterialTheme.typography.headlineSmall,
        color = TextPrimary,
        textAlign = TextAlign.Center,
    )
    Text(
        text = stringResource(Res.string.onboarding_method_subtitle),
        style = MaterialTheme.typography.bodyMedium,
        color = TextMuted,
        textAlign = TextAlign.Center,
    )
    MethodOptionCard(
        icon = Icons.Rounded.QrCode2,
        title = stringResource(Res.string.onboarding_method_qr),
        description = stringResource(Res.string.onboarding_method_qr_desc),
        recommended = isDesktop,
        onClick = onSelectQr,
    )
    MethodOptionCard(
        icon = Icons.Rounded.Dialpad,
        title = stringResource(Res.string.onboarding_method_code),
        description = stringResource(Res.string.onboarding_method_code_desc),
        recommended = !isDesktop,
        onClick = onSelectCode,
    )
}

@Composable
private fun MethodOptionCard(
    icon: ImageVector,
    title: String,
    description: String,
    recommended: Boolean,
    onClick: () -> Unit,
) {
    WwCard(
        modifier = Modifier.fillMaxWidth(),
        borderColor = if (recommended) AccentCyan.copy(alpha = 0.6f) else StrokeSubtle,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.Space16),
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(Shapes.StatBox)
                    .background(BgSurfaceAlt),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (recommended) AccentCyan else TextPrimary,
                    modifier = Modifier.size(26.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(Dimens.Space4),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                    )
                    if (recommended) {
                        StatusPill(
                            text = stringResource(Res.string.onboarding_recommended),
                            color = AccentCyan,
                        )
                    }
                }
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
            }
        }
    }
}

@Composable
private fun QrStep(
    qrCode: String?,
    qrGeneration: Int,
    isLoading: Boolean,
    error: String?,
    onRetry: () -> Unit,
    onBack: () -> Unit,
) {
    Text(
        text = stringResource(Res.string.onboarding_qr_title),
        style = MaterialTheme.typography.headlineSmall,
        color = TextPrimary,
    )
    QrCodeView(
        code = qrCode,
        generation = qrGeneration,
        size = 260.dp,
    )
    if (isLoading && qrCode == null) {
        Text(
            text = stringResource(Res.string.onboarding_qr_loading),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )
    }
    Text(
        text = stringResource(Res.string.onboarding_qr_steps),
        style = MaterialTheme.typography.bodyMedium,
        color = TextMuted,
        textAlign = TextAlign.Center,
    )
    if (error != null) {
        WwCard(
            modifier = Modifier.fillMaxWidth(),
            borderColor = AccentRed,
        ) {
            Text(text = error, style = MaterialTheme.typography.bodySmall, color = AccentRed)
            Spacer(modifier = Modifier.height(Dimens.Space8))
            WwSecondaryButton(
                text = stringResource(Res.string.onboarding_method_qr),
                onClick = onRetry,
                borderColor = AccentRed.copy(alpha = 0.6f),
                contentColor = AccentRed,
            )
        }
    }
    WwSecondaryButton(
        text = stringResource(Res.string.action_back),
        onClick = onBack,
        icon = Icons.AutoMirrored.Rounded.ArrowBack,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun CodeStep(
    phoneInput: String,
    pairCode: String?,
    isLoading: Boolean,
    phoneInvalid: Boolean,
    error: String?,
    onPhoneChange: (String) -> Unit,
    onRequestCode: () -> Unit,
    onCopyCode: (String) -> Unit,
    onBack: () -> Unit,
) {
    var copied by remember(pairCode) { mutableStateOf(false) }

    Text(
        text = stringResource(Res.string.onboarding_code_title),
        style = MaterialTheme.typography.headlineSmall,
        color = TextPrimary,
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Dimens.Space6),
    ) {
        Text(
            text = stringResource(Res.string.onboarding_code_label),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Dimens.MinTouchTarget)
                .clip(Shapes.Field)
                .background(BgInput)
                .border(
                    Dimens.BorderWidth,
                    if (phoneInvalid) AccentRed else StrokeSubtle,
                    Shapes.Field,
                )
                .padding(horizontal = Dimens.Space12, vertical = Dimens.Space12),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (phoneInput.isEmpty()) {
                Text(
                    text = stringResource(Res.string.onboarding_code_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                )
            }
            BasicTextField(
                value = phoneInput,
                onValueChange = onPhoneChange,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary),
                cursorBrush = SolidColor(AccentCyan),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (phoneInvalid) {
            Text(
                text = stringResource(Res.string.onboarding_code_invalid_phone),
                style = MaterialTheme.typography.bodySmall,
                color = AccentRed,
            )
        }
    }

    WwPrimaryButton(
        text = stringResource(Res.string.onboarding_code_get),
        onClick = onRequestCode,
        enabled = !isLoading,
        modifier = Modifier.fillMaxWidth(),
    )

    if (isLoading) {
        CircularProgressIndicator(color = AccentCyan)
    }

    if (pairCode != null) {
        WwCard(
            modifier = Modifier.fillMaxWidth(),
            borderColor = AccentCyan.copy(alpha = 0.6f),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Dimens.Space12),
            ) {
                Text(
                    text = pairCode,
                    style = PairCodeTextStyle,
                    textAlign = TextAlign.Center,
                )
                WwSecondaryButton(
                    text = stringResource(if (copied) Res.string.action_copied else Res.string.action_copy),
                    onClick = {
                        onCopyCode(pairCode)
                        copied = true
                    },
                    icon = Icons.Rounded.ContentCopy,
                    borderColor = AccentCyan.copy(alpha = 0.5f),
                    contentColor = AccentCyan,
                )
            }
        }
    }

    Text(
        text = stringResource(Res.string.onboarding_code_steps),
        style = MaterialTheme.typography.bodyMedium,
        color = TextMuted,
        textAlign = TextAlign.Center,
    )

    if (error != null) {
        Text(
            text = error,
            style = MaterialTheme.typography.bodySmall,
            color = AccentRed,
            textAlign = TextAlign.Center,
        )
    }

    WwSecondaryButton(
        text = stringResource(Res.string.action_back),
        onClick = onBack,
        icon = Icons.AutoMirrored.Rounded.ArrowBack,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun SuccessPrivacyStep(
    isDesktop: Boolean,
    onOpenWhatsApp: () -> Unit,
    onNext: () -> Unit,
) {
    Icon(
        imageVector = Icons.Rounded.CheckCircle,
        contentDescription = null,
        tint = AccentGreen,
        modifier = Modifier.size(64.dp),
    )
    Text(
        text = stringResource(Res.string.onboarding_success_title),
        style = MaterialTheme.typography.headlineSmall,
        color = TextPrimary,
    )
    Text(
        text = stringResource(Res.string.onboarding_success_subtitle),
        style = MaterialTheme.typography.bodyMedium,
        color = TextMuted,
        textAlign = TextAlign.Center,
    )
    PrivacyGuideCard(onOpenWhatsApp = onOpenWhatsApp)
    WwPrimaryButton(
        text = stringResource(if (isDesktop) Res.string.onboarding_finish else Res.string.action_continue),
        onClick = onNext,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun PermissionsStep(
    platform: PlatformHooks,
    onFinish: () -> Unit,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var resumeTick by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val batteryExempt = remember(resumeTick) { platform.isIgnoringBatteryOptimizations() }

    Text(
        text = stringResource(Res.string.onboarding_permissions_title),
        style = MaterialTheme.typography.headlineSmall,
        color = TextPrimary,
        textAlign = TextAlign.Center,
    )
    Text(
        text = stringResource(Res.string.onboarding_permissions_subtitle),
        style = MaterialTheme.typography.bodyMedium,
        color = TextMuted,
        textAlign = TextAlign.Center,
    )

    WwCard(modifier = Modifier.fillMaxWidth()) {
        WwSecondaryButton(
            text = stringResource(Res.string.onboarding_perm_notification),
            onClick = platform::requestNotificationPermission,
            icon = Icons.Rounded.NotificationsActive,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(Dimens.Space12))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(Res.string.onboarding_perm_battery),
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
            )
            if (batteryExempt != null) {
                StatusPill(
                    text = stringResource(
                        if (batteryExempt) {
                            Res.string.settings_battery_exempt
                        } else {
                            Res.string.settings_battery_restricted
                        },
                    ),
                    color = if (batteryExempt) AccentGreen else AccentRed,
                )
            }
        }
        Spacer(modifier = Modifier.height(Dimens.Space8))
        WwSecondaryButton(
            text = stringResource(Res.string.onboarding_perm_battery),
            onClick = platform::requestIgnoreBatteryOptimizations,
            icon = Icons.Rounded.BatteryChargingFull,
            modifier = Modifier.fillMaxWidth(),
        )
    }

    WwPrimaryButton(
        text = stringResource(Res.string.onboarding_finish),
        onClick = onFinish,
        modifier = Modifier.fillMaxWidth(),
    )
}
