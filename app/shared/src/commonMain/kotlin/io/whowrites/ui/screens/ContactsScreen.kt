package io.whowrites.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import io.whowrites.model.Contact
import io.whowrites.shared.resources.Res
import io.whowrites.shared.resources.contact_vip_cd
import io.whowrites.shared.resources.contacts_empty_subtitle
import io.whowrites.shared.resources.contacts_empty_title
import io.whowrites.shared.resources.contacts_row_ghosts
import io.whowrites.shared.resources.contacts_row_ghosts_with_last
import io.whowrites.shared.resources.contacts_segment_contacts
import io.whowrites.shared.resources.contacts_segment_groups
import io.whowrites.shared.resources.contacts_segment_rules
import io.whowrites.shared.resources.contacts_select_prompt_subtitle
import io.whowrites.shared.resources.contacts_select_prompt_title
import io.whowrites.shared.resources.contacts_sort_cd
import io.whowrites.shared.resources.contacts_sort_ghosts
import io.whowrites.shared.resources.contacts_sort_last_typing
import io.whowrites.shared.resources.contacts_sort_name
import io.whowrites.shared.resources.contacts_summary
import io.whowrites.shared.resources.contacts_title
import io.whowrites.ui.components.Avatar
import io.whowrites.ui.components.CoreErrorCard
import io.whowrites.ui.components.EmptyStateView
import io.whowrites.ui.components.FilterChipRow
import io.whowrites.ui.components.ModePill
import io.whowrites.ui.components.WwSearchField
import io.whowrites.ui.theme.AccentAmber
import io.whowrites.ui.theme.AccentCyan
import io.whowrites.ui.theme.BgMain
import io.whowrites.ui.theme.BgSurface
import io.whowrites.ui.theme.BgSurfaceAlt
import io.whowrites.ui.theme.Dimens
import io.whowrites.ui.theme.Shapes
import io.whowrites.ui.theme.StrokeSubtle
import io.whowrites.ui.theme.TextMuted
import io.whowrites.ui.theme.TextPrimary
import io.whowrites.util.displayName
import io.whowrites.util.formatRelativeDateTime
import io.whowrites.viewmodel.ContactDetailUiState
import io.whowrites.viewmodel.ContactsSegment
import io.whowrites.viewmodel.ContactsSort
import io.whowrites.viewmodel.ContactsUiState
import org.jetbrains.compose.resources.stringResource

@Composable
fun ContactsScreen(
    uiState: ContactsUiState,
    detailUiState: ContactDetailUiState,
    nowMs: Long,
    isDualPane: Boolean,
    screenPadding: Dp,
    searchFocusRequester: FocusRequester,
    isEnglish: Boolean,
    onSegmentChange: (ContactsSegment) -> Unit,
    onSortChange: (ContactsSort) -> Unit,
    onQueryChange: (String) -> Unit,
    onSelectContact: (String) -> Unit,
    onRetry: () -> Unit,
    onDetailSetMode: (String) -> Unit,
    onDetailClearRule: () -> Unit,
    onDetailSetVip: (Boolean) -> Unit,
    onDetailSetParticipantRule: (String, String) -> Unit,
    onDetailDeleteParticipantRule: (String) -> Unit,
    onDetailLoadMoreSessions: () -> Unit,
    onDetailDeleteSession: (String) -> Unit,
    onDetailRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (isDualPane) {
        Row(modifier = modifier.fillMaxSize()) {
            ContactsListPane(
                uiState = uiState,
                nowMs = nowMs,
                screenPadding = screenPadding,
                searchFocusRequester = searchFocusRequester,
                isEnglish = isEnglish,
                onSegmentChange = onSegmentChange,
                onSortChange = onSortChange,
                onQueryChange = onQueryChange,
                onSelectContact = onSelectContact,
                onRetry = onRetry,
                modifier = Modifier
                    .width(Dimens.DualPaneListWidth)
                    .fillMaxHeight(),
            )
            VerticalDivider(color = StrokeSubtle, thickness = Dimens.BorderWidth)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(BgMain),
            ) {
                if (uiState.selectedContactId != null) {
                    ContactDetailContent(
                        uiState = detailUiState,
                        screenPadding = screenPadding,
                        showBackButton = false,
                        isEnglish = isEnglish,
                        onBack = {},
                        onSetMode = onDetailSetMode,
                        onClearRule = onDetailClearRule,
                        onSetVip = onDetailSetVip,
                        onSetParticipantRule = onDetailSetParticipantRule,
                        onDeleteParticipantRule = onDetailDeleteParticipantRule,
                        onLoadMoreSessions = onDetailLoadMoreSessions,
                        onDeleteSession = onDetailDeleteSession,
                        onRetry = onDetailRetry,
                    )
                } else {
                    EmptyStateView(
                        icon = Icons.Rounded.People,
                        title = stringResource(Res.string.contacts_select_prompt_title),
                        subtitle = stringResource(Res.string.contacts_select_prompt_subtitle),
                    )
                }
            }
        }
    } else {
        ContactsListPane(
            uiState = uiState,
            nowMs = nowMs,
            screenPadding = screenPadding,
            searchFocusRequester = searchFocusRequester,
            isEnglish = isEnglish,
            onSegmentChange = onSegmentChange,
            onSortChange = onSortChange,
            onQueryChange = onQueryChange,
            onSelectContact = onSelectContact,
            onRetry = onRetry,
            modifier = modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun ContactsListPane(
    uiState: ContactsUiState,
    nowMs: Long,
    screenPadding: Dp,
    searchFocusRequester: FocusRequester,
    isEnglish: Boolean,
    onSegmentChange: (ContactsSegment) -> Unit,
    onSortChange: (ContactsSort) -> Unit,
    onQueryChange: (String) -> Unit,
    onSelectContact: (String) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var sortMenuExpanded by remember { mutableStateOf(false) }

    val segmentLabels = mapOf(
        ContactsSegment.CONTACTS to stringResource(Res.string.contacts_segment_contacts),
        ContactsSegment.GROUPS to stringResource(Res.string.contacts_segment_groups),
        ContactsSegment.WITH_RULES to stringResource(Res.string.contacts_segment_rules),
    )

    Column(
        modifier = modifier
            .background(BgMain)
            .padding(horizontal = screenPadding),
    ) {
        Spacer(modifier = Modifier.height(Dimens.Space16))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(Dimens.Space4),
            ) {
                Text(
                    text = stringResource(Res.string.contacts_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary,
                )
                Text(
                    text = stringResource(
                        Res.string.contacts_summary,
                        uiState.contactCount,
                        uiState.groupCount,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
            }

            Box {
                IconButton(onClick = { sortMenuExpanded = true }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Sort,
                        contentDescription = stringResource(Res.string.contacts_sort_cd),
                        tint = TextPrimary,
                    )
                }
                DropdownMenu(
                    expanded = sortMenuExpanded,
                    onDismissRequest = { sortMenuExpanded = false },
                    containerColor = BgSurface,
                ) {
                    SortMenuItem(
                        label = stringResource(Res.string.contacts_sort_ghosts),
                        selected = uiState.sort == ContactsSort.MOST_GHOSTS,
                        onClick = {
                            sortMenuExpanded = false
                            onSortChange(ContactsSort.MOST_GHOSTS)
                        },
                    )
                    SortMenuItem(
                        label = stringResource(Res.string.contacts_sort_name),
                        selected = uiState.sort == ContactsSort.NAME,
                        onClick = {
                            sortMenuExpanded = false
                            onSortChange(ContactsSort.NAME)
                        },
                    )
                    SortMenuItem(
                        label = stringResource(Res.string.contacts_sort_last_typing),
                        selected = uiState.sort == ContactsSort.LAST_TYPING,
                        onClick = {
                            sortMenuExpanded = false
                            onSortChange(ContactsSort.LAST_TYPING)
                        },
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(Dimens.Space12))

        WwSearchField(
            value = uiState.query,
            onValueChange = onQueryChange,
            focusRequester = searchFocusRequester,
        )

        Spacer(modifier = Modifier.height(Dimens.Space10))

        FilterChipRow(
            items = ContactsSegment.entries,
            selected = uiState.segment,
            labelOf = { segmentLabels[it] ?: it.name },
            onSelect = onSegmentChange,
        )

        Spacer(modifier = Modifier.height(Dimens.Space12))

        if (uiState.error != null) {
            CoreErrorCard(
                message = uiState.error,
                onRetry = onRetry,
                modifier = Modifier.padding(bottom = Dimens.Space12),
            )
        }

        when {
            uiState.isLoading && uiState.displayedContacts.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = AccentCyan)
                }
            }
            uiState.displayedContacts.isEmpty() && uiState.error == null -> {
                EmptyStateView(
                    icon = Icons.Rounded.People,
                    title = stringResource(Res.string.contacts_empty_title),
                    subtitle = stringResource(Res.string.contacts_empty_subtitle),
                )
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(Dimens.CardSpacing),
                    contentPadding = PaddingValues(bottom = Dimens.Space24),
                ) {
                    items(
                        items = uiState.displayedContacts,
                        key = { it.id },
                    ) { contact ->
                        ContactRow(
                            contact = contact,
                            lastTypingAt = uiState.lastTypingByContact[contact.id],
                            nowMs = nowMs,
                            selected = contact.id == uiState.selectedContactId,
                            isEnglish = isEnglish,
                            onClick = { onSelectContact(contact.id) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SortMenuItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = {
            Text(
                text = label,
                color = if (selected) AccentCyan else TextPrimary,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
        },
        onClick = onClick,
    )
}

@Composable
private fun ContactRow(
    contact: Contact,
    lastTypingAt: Long?,
    nowMs: Long,
    selected: Boolean,
    isEnglish: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val name = contact.displayName()

    val subtitle = if (lastTypingAt != null && lastTypingAt > 0L) {
        stringResource(
            Res.string.contacts_row_ghosts_with_last,
            contact.ghostCount,
            formatRelativeDateTime(lastTypingAt, nowMs, isEnglish = isEnglish),
        )
    } else {
        stringResource(Res.string.contacts_row_ghosts, contact.ghostCount)
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(Shapes.Card)
            .hoverable(interactionSource)
            .clickable(onClick = onClick),
        color = if (selected || isHovered) BgSurfaceAlt else BgSurface,
        shape = Shapes.Card,
        border = BorderStroke(
            Dimens.BorderWidth,
            if (selected) AccentCyan.copy(alpha = 0.65f) else StrokeSubtle,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Dimens.CardPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.Space12),
        ) {
            Avatar(name = name, size = Dimens.AvatarSmall)

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(Dimens.Space4),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Dimens.Space6),
                ) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (contact.vip) {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = stringResource(Res.string.contact_vip_cd),
                            tint = AccentAmber,
                            modifier = Modifier.size(Dimens.IconVip),
                        )
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (!contact.mode.isNullOrBlank()) {
                ModePill(mode = contact.mode)
            }
        }
    }
}
