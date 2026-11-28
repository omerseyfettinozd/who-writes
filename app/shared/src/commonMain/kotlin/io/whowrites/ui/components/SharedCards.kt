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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import io.whowrites.model.RuleMode
import io.whowrites.shared.resources.Res
import io.whowrites.shared.resources.action_cancel
import io.whowrites.shared.resources.action_confirm
import io.whowrites.shared.resources.action_retry
import io.whowrites.shared.resources.contact_rule_card_title
import io.whowrites.shared.resources.error_core_connection
import io.whowrites.shared.resources.mode_all
import io.whowrites.shared.resources.mode_contact_setting_in_use
import io.whowrites.shared.resources.mode_default_in_use
import io.whowrites.shared.resources.mode_desc_all
import io.whowrites.shared.resources.mode_desc_ghost
import io.whowrites.shared.resources.mode_desc_log
import io.whowrites.shared.resources.mode_desc_off
import io.whowrites.shared.resources.mode_group_setting_in_use
import io.whowrites.shared.resources.mode_reset_default
import io.whowrites.shared.resources.mode_short_all
import io.whowrites.shared.resources.mode_short_ghost
import io.whowrites.shared.resources.mode_short_log
import io.whowrites.shared.resources.mode_short_off
import io.whowrites.shared.resources.mode_ghost
import io.whowrites.shared.resources.mode_log
import io.whowrites.shared.resources.mode_off
import io.whowrites.shared.resources.privacy_desc
import io.whowrites.shared.resources.privacy_open_whatsapp
import io.whowrites.shared.resources.privacy_step_1
import io.whowrites.shared.resources.privacy_step_2
import io.whowrites.shared.resources.privacy_step_3
import io.whowrites.shared.resources.privacy_title
import io.whowrites.ui.theme.AccentAmber
import io.whowrites.ui.theme.AccentBlue
import io.whowrites.ui.theme.AccentCyan
import io.whowrites.ui.theme.AccentRed
import io.whowrites.ui.theme.BgSurface
import io.whowrites.ui.theme.Dimens
import io.whowrites.ui.theme.Shapes
import io.whowrites.ui.theme.StrokeSubtle
import io.whowrites.ui.theme.TextMuted
import io.whowrites.ui.theme.TextPrimary
import io.whowrites.viewmodel.ModeSource
import io.whowrites.viewmodel.ResolvedRuleMode
import org.jetbrains.compose.resources.stringResource

/**
 * Primary action button (9dp corner, AccentBlue fill, min 48dp height).
 */
@Composable
fun WwPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    containerColor: Color = AccentBlue,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = Dimens.MinTouchTarget),
        shape = Shapes.Button,
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = Color.White,
            disabledContainerColor = containerColor.copy(alpha = 0.35f),
            disabledContentColor = Color.White.copy(alpha = 0.6f),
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
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = Color.White,
        )
    }
}

/**
 * Secondary outlined button (9dp corner, BgSurface fill, StrokeSubtle or custom border).
 */
@Composable
fun WwSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    borderColor: Color = StrokeSubtle,
    contentColor: Color = TextPrimary,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = Dimens.MinTouchTarget),
        shape = Shapes.Button,
        border = BorderStroke(Dimens.BorderWidth, borderColor),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = BgSurface,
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
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = contentColor,
        )
    }
}

/**
 * Danger action button styled in AccentRed.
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
        WwSecondaryButton(
            text = text,
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            icon = icon,
            borderColor = AccentRed.copy(alpha = 0.65f),
            contentColor = AccentRed,
        )
    } else {
        WwPrimaryButton(
            text = text,
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            icon = icon,
            containerColor = AccentRed,
        )
    }
}

/**
 * Error card with AccentRed border and Retry button per DESIGN §3.1.
 */
@Composable
fun CoreErrorCard(
    message: String?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    WwCard(
        modifier = modifier.fillMaxWidth(),
        borderColor = AccentRed,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.Space10),
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = AccentRed,
                modifier = Modifier.size(Dimens.IconNav),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(Res.string.error_core_connection),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                if (!message.isNullOrBlank()) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(Dimens.Space12))
        WwSecondaryButton(
            text = stringResource(Res.string.action_retry),
            onClick = onRetry,
            borderColor = AccentRed.copy(alpha = 0.6f),
            contentColor = AccentRed,
        )
    }
}

/**
 * Privacy guide card (AccentAmber 0.5 border) shared by Settings §3.4 and Onboarding §3.5.
 */
@Composable
fun PrivacyGuideCard(
    onOpenWhatsApp: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    WwCard(
        modifier = modifier.fillMaxWidth(),
        borderColor = AccentAmber.copy(alpha = 0.5f),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
        ) {
            Icon(
                imageVector = Icons.Rounded.Security,
                contentDescription = null,
                tint = AccentAmber,
                modifier = Modifier.size(Dimens.IconInline),
            )
            Text(
                text = stringResource(Res.string.privacy_title),
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
            )
        }
        Spacer(modifier = Modifier.height(Dimens.Space6))
        Text(
            text = stringResource(Res.string.privacy_desc),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )
        Spacer(modifier = Modifier.height(Dimens.Space10))
        Column(verticalArrangement = Arrangement.spacedBy(Dimens.Space6)) {
            Text(
                text = stringResource(Res.string.privacy_step_1),
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
            )
            Text(
                text = stringResource(Res.string.privacy_step_2),
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
            )
            Text(
                text = stringResource(Res.string.privacy_step_3),
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
            )
        }
        if (onOpenWhatsApp != null) {
            Spacer(modifier = Modifier.height(Dimens.Space12))
            WwSecondaryButton(
                text = stringResource(Res.string.privacy_open_whatsapp),
                onClick = onOpenWhatsApp,
                icon = Icons.AutoMirrored.Rounded.OpenInNew,
                borderColor = AccentAmber.copy(alpha = 0.5f),
                contentColor = AccentAmber,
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
 * Uses [ResolvedRuleMode] from `RuleEditor.resolve` so pre-selection matches every other picker.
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

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BgSurface,
        title = {
            Text(
                text = "${stringResource(Res.string.contact_rule_card_title)} · $targetName",
                color = TextPrimary,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.Space8)) {
                if (!resolved.hasOwnRule) {
                    Text(
                        text = modeSourceNote(resolved.source),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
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
                    color = TextMuted,
                )
                if (resolved.hasOwnRule && onResetToDefault != null) {
                    TextButton(
                        onClick = {
                            onResetToDefault()
                            onDismiss()
                        },
                        contentPadding = PaddingValues(horizontal = Dimens.Space4),
                    ) {
                        Text(
                            text = stringResource(Res.string.mode_reset_default),
                            color = AccentCyan,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(selected)
                    onDismiss()
                },
            ) {
                Text(
                    text = stringResource(Res.string.action_confirm),
                    color = AccentBlue,
                    fontWeight = FontWeight.Bold,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(Res.string.action_cancel), color = TextMuted)
            }
        },
    )
}
