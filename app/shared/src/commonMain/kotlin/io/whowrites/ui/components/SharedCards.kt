package io.whowrites.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import io.whowrites.util.normalizeDisplayText
import io.whowrites.model.RuleMode
import io.whowrites.shared.resources.Res
import io.whowrites.shared.resources.action_cancel
import io.whowrites.shared.resources.action_confirm
import io.whowrites.shared.resources.action_retry
import io.whowrites.shared.resources.contact_rule_card_title
import io.whowrites.shared.resources.error_already_paired
import io.whowrites.shared.resources.error_core_connection
import io.whowrites.shared.resources.error_invalid_request
import io.whowrites.shared.resources.error_unpaired
import io.whowrites.shared.resources.error_whatsapp
import io.whowrites.viewmodel.CoreErrors
import io.whowrites.shared.resources.mode_all
import io.whowrites.shared.resources.mode_contact_setting_in_use
import io.whowrites.shared.resources.mode_default_in_use
import io.whowrites.shared.resources.mode_desc_all
import io.whowrites.shared.resources.mode_desc_ghost
import io.whowrites.shared.resources.mode_desc_log
import io.whowrites.shared.resources.mode_desc_off
import io.whowrites.shared.resources.mode_ghost
import io.whowrites.shared.resources.mode_group_setting_in_use
import io.whowrites.shared.resources.mode_log
import io.whowrites.shared.resources.mode_off
import io.whowrites.shared.resources.mode_reset_default
import io.whowrites.shared.resources.mode_short_all
import io.whowrites.shared.resources.mode_short_ghost
import io.whowrites.shared.resources.mode_short_log
import io.whowrites.shared.resources.mode_short_off
import io.whowrites.shared.resources.privacy_desc
import io.whowrites.shared.resources.privacy_open_whatsapp
import io.whowrites.shared.resources.privacy_step_1
import io.whowrites.shared.resources.privacy_step_2
import io.whowrites.shared.resources.privacy_step_3
import io.whowrites.shared.resources.privacy_title
import io.whowrites.ui.theme.CardOutline
import io.whowrites.ui.theme.Dimens
import io.whowrites.ui.theme.ErrorBorder
import io.whowrites.ui.theme.ErrorRed
import io.whowrites.ui.theme.EspressoText
import io.whowrites.ui.theme.KahvePrimary
import io.whowrites.ui.theme.KremaSurface
import io.whowrites.ui.theme.MutedText
import io.whowrites.ui.theme.OnPrimaryCream
import io.whowrites.ui.theme.SecondaryButtonBg
import io.whowrites.ui.theme.SecondaryText
import io.whowrites.ui.theme.Shapes
import io.whowrites.ui.theme.TarcinBorder
import io.whowrites.ui.theme.TarcinContainer
import io.whowrites.ui.theme.TarcinText
import io.whowrites.viewmodel.ModeSource
import io.whowrites.viewmodel.ResolvedRuleMode
import org.jetbrains.compose.resources.stringResource

/**
 * Primary action button (full-round pill, Kahve #6F4326 fill, #FFF6EC label, min 44dp height).
 */
@Composable
fun WwPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    containerColor: Color = KahvePrimary,
    contentColor: Color = OnPrimaryCream,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = Dimens.MinTouchTarget),
        shape = Shapes.Button,
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = containerColor.copy(alpha = 0.4f),
            disabledContentColor = contentColor.copy(alpha = 0.7f),
        ),
        contentPadding = PaddingValues(horizontal = Dimens.Space20, vertical = Dimens.Space10),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(Dimens.IconInline),
            )
            Spacer(modifier = Modifier.width(Dimens.Space8))
        }
        Text(
            text = text,
            fontSize = 15.sp,
            fontWeight = FontWeight.ExtraBold,
            color = contentColor,
            maxLines = 1,
        )
    }
}

/**
 * Secondary button (full-round pill, #F1E6D6 fill, #2B1D14 label, min 44dp height).
 */
@Composable
fun WwSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    containerColor: Color = SecondaryButtonBg,
    borderColor: Color? = null,
    contentColor: Color = EspressoText,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = Dimens.MinTouchTarget),
        shape = Shapes.Button,
        border = borderColor?.let { BorderStroke(Dimens.BorderWidth, it) },
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
        contentPadding = PaddingValues(horizontal = Dimens.Space16, vertical = Dimens.Space10),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(Dimens.IconInline),
            )
            Spacer(modifier = Modifier.width(Dimens.Space8))
        }
        Text(
            text = text,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = contentColor,
            maxLines = 1,
        )
    }
}

/**
 * Danger action button styled in ErrorRed (#A3261C) with #C7867E outline (`Ayarlar.dc.html`).
 */
@Composable
fun WwDangerButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    outlined: Boolean = true,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    if (outlined) {
        OutlinedButton(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier.heightIn(min = 50.dp),
            shape = Shapes.Button,
            border = BorderStroke(Dimens.DangerBorderWidth, ErrorBorder),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = Color.Transparent,
                contentColor = ErrorRed,
            ),
            contentPadding = PaddingValues(horizontal = Dimens.Space20, vertical = Dimens.Space12),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(Dimens.IconInline),
                )
                Spacer(modifier = Modifier.width(Dimens.Space8))
            }
            Text(
                text = text,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                color = ErrorRed,
                maxLines = 1,
            )
        }
    } else {
        WwPrimaryButton(
            text = text,
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            icon = icon,
            containerColor = ErrorRed,
            contentColor = OnPrimaryCream,
        )
    }
}

/**
 * Error card with #C7867E border and Retry button.
 */
/**
 * Maps the ViewModel-level error constants to localized (tr/en) resources.
 * Raw exception text never reaches the UI; unknown values fall back to the generic connection error.
 */
@Composable
fun localizedCoreError(message: String?): String? = when (message) {
    null -> null
    CoreErrors.WHATSAPP_ERROR -> stringResource(Res.string.error_whatsapp)
    CoreErrors.INVALID_REQUEST -> stringResource(Res.string.error_invalid_request)
    CoreErrors.UNPAIRED -> stringResource(Res.string.error_unpaired)
    CoreErrors.ALREADY_PAIRED -> stringResource(Res.string.error_already_paired)
    else -> stringResource(Res.string.error_core_connection)
}

@Composable
fun CoreErrorCard(
    message: String?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    WwCard(
        modifier = modifier.fillMaxWidth(),
        borderColor = ErrorBorder,
        containerColor = TarcinContainer,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.Space10),
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = ErrorRed,
                modifier = Modifier.size(Dimens.IconNav),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(Res.string.error_core_connection),
                    style = MaterialTheme.typography.titleMedium,
                    color = EspressoText,
                )
                val detail = localizedCoreError(message)
                if (!detail.isNullOrBlank() && message != CoreErrors.CORE_CONNECTION) {
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = SecondaryText,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(Dimens.Space12))
        WwSecondaryButton(
            text = stringResource(Res.string.action_retry),
            onClick = onRetry,
            containerColor = KremaSurface,
            borderColor = ErrorBorder,
            contentColor = ErrorRed,
        )
    }
}

/**
 * Privacy guide card shared by Settings and Onboarding.
 */
@Composable
fun PrivacyGuideCard(
    onOpenWhatsApp: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    WwCard(
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
        ) {
            Icon(
                imageVector = Icons.Rounded.Security,
                contentDescription = null,
                tint = KahvePrimary,
                modifier = Modifier.size(Dimens.IconInline),
            )
            Text(
                text = stringResource(Res.string.privacy_title),
                style = MaterialTheme.typography.titleMedium,
                color = EspressoText,
            )
        }
        Spacer(modifier = Modifier.height(Dimens.Space6))
        Text(
            text = stringResource(Res.string.privacy_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MutedText,
        )
        Spacer(modifier = Modifier.height(Dimens.Space10))
        Column(verticalArrangement = Arrangement.spacedBy(Dimens.Space6)) {
            Text(
                text = stringResource(Res.string.privacy_step_1),
                style = MaterialTheme.typography.bodyMedium,
                color = EspressoText,
            )
            Text(
                text = stringResource(Res.string.privacy_step_2),
                style = MaterialTheme.typography.bodyMedium,
                color = EspressoText,
            )
            Text(
                text = stringResource(Res.string.privacy_step_3),
                style = MaterialTheme.typography.bodyMedium,
                color = EspressoText,
            )
        }
        if (onOpenWhatsApp != null) {
            Spacer(modifier = Modifier.height(Dimens.Space12))
            WwSecondaryButton(
                text = stringResource(Res.string.privacy_open_whatsapp),
                onClick = onOpenWhatsApp,
                icon = Icons.AutoMirrored.Rounded.OpenInNew,
                containerColor = SecondaryButtonBg,
                borderColor = CardOutline,
                contentColor = KahvePrimary,
            )
        }
    }
}

/** Short, never-truncated labels for 4-way selectors: Hepsi · Silme · Sessiz · Kapalı. */
@Composable
fun ruleModeShortLabel(mode: String): String = when (mode) {
    RuleMode.ALL -> stringResource(Res.string.mode_short_all)
    RuleMode.GHOST -> stringResource(Res.string.mode_short_ghost)
    RuleMode.LOG -> stringResource(Res.string.mode_short_log)
    else -> stringResource(Res.string.mode_short_off)
}

/** Short labels for all four modes, resolved in composition (selectors take a plain lambda). */
@Composable
fun modeShortLabels(): Map<String, String> = mapOf(
    RuleMode.ALL to ruleModeShortLabel(RuleMode.ALL),
    RuleMode.GHOST to ruleModeShortLabel(RuleMode.GHOST),
    RuleMode.LOG to ruleModeShortLabel(RuleMode.LOG),
    RuleMode.OFF to ruleModeShortLabel(RuleMode.OFF),
)

/** One-line description of what a mode does. */
@Composable
fun ruleModeDescription(mode: String): String = when (mode) {
    RuleMode.ALL -> stringResource(Res.string.mode_desc_all)
    RuleMode.GHOST -> stringResource(Res.string.mode_desc_ghost)
    RuleMode.LOG -> stringResource(Res.string.mode_desc_log)
    else -> stringResource(Res.string.mode_desc_off)
}

@Composable
fun ruleModeLabel(mode: String): String = when (mode) {
    RuleMode.ALL -> stringResource(Res.string.mode_all)
    RuleMode.GHOST -> stringResource(Res.string.mode_ghost)
    RuleMode.LOG -> stringResource(Res.string.mode_log)
    else -> stringResource(Res.string.mode_off)
}

@Composable
fun modeSourceNote(source: ModeSource): String = when (source) {
    ModeSource.GROUP_RULE -> stringResource(Res.string.mode_group_setting_in_use)
    ModeSource.CONTACT_RULE -> stringResource(Res.string.mode_contact_setting_in_use)
    else -> stringResource(Res.string.mode_default_in_use)
}

/**
 * Quick dialog to pick a notification rule mode for a contact or group participant.
 */
@Composable
fun QuickRuleDialog(
    targetName: String,
    resolved: ResolvedRuleMode,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    onResetToDefault: (() -> Unit)? = null,
) {
    var selected by remember(targetName, resolved.selectedMode, resolved.hasOwnRule) {
        mutableStateOf(resolved.selectedMode)
    }
    val allModes = listOf(RuleMode.ALL, RuleMode.GHOST, RuleMode.LOG, RuleMode.OFF)
    val labels = allModes.associateWith { ruleModeShortLabel(it) }

    val cleanTargetName = normalizeDisplayText(targetName)

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = Shapes.Card,
            color = KremaSurface,
            border = BorderStroke(Dimens.BorderWidth, CardOutline),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(Dimens.Space20),
                verticalArrangement = Arrangement.spacedBy(Dimens.Space8),
            ) {
                Text(
                    text = "${stringResource(Res.string.contact_rule_card_title)} · $cleanTargetName",
                    style = MaterialTheme.typography.titleLarge,
                    color = EspressoText,
                    maxLines = 2,
                )
                if (!resolved.hasOwnRule) {
                    Text(
                        text = modeSourceNote(resolved.source),
                        style = MaterialTheme.typography.labelSmall,
                        color = MutedText,
                    )
                }
                SegmentedSelector(
                    options = allModes,
                    selected = selected,
                    labelOf = { labels[it] ?: it },
                    onSelect = { selected = it },
                )
                Text(
                    text = ruleModeDescription(selected),
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedText,
                )
                if (resolved.hasOwnRule && onResetToDefault != null) {
                    TextButton(
                        onClick = {
                            onResetToDefault()
                            onDismiss()
                        },
                        modifier = Modifier.heightIn(min = Dimens.MinTouchTarget),
                        contentPadding = PaddingValues(horizontal = Dimens.Space4, vertical = Dimens.Space4),
                    ) {
                        Text(
                            text = stringResource(Res.string.mode_reset_default),
                            color = KahvePrimary,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Dimens.Space8, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(text = stringResource(Res.string.action_cancel), color = MutedText)
                    }
                    TextButton(
                        onClick = {
                            onConfirm(selected)
                            onDismiss()
                        },
                    ) {
                        Text(
                            text = stringResource(Res.string.action_confirm),
                            color = KahvePrimary,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                }
            }
        }
    }
}
