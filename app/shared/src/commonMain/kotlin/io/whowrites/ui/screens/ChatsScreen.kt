package io.whowrites.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.whowrites.model.ChatSummary
import io.whowrites.shared.resources.Res
import io.whowrites.shared.resources.action_close
import io.whowrites.shared.resources.chats_active_only
import io.whowrites.shared.resources.chats_all_summary
import io.whowrites.shared.resources.chats_chip_groups_count
import io.whowrites.shared.resources.chats_chip_people_count
import io.whowrites.shared.resources.chats_empty_active_subtitle
import io.whowrites.shared.resources.chats_empty_all_subtitle
import io.whowrites.shared.resources.chats_empty_title
import io.whowrites.shared.resources.chats_search_cd
import io.whowrites.shared.resources.chats_section_groups
import io.whowrites.shared.resources.chats_section_people
import io.whowrites.shared.resources.chats_select_prompt_subtitle
import io.whowrites.shared.resources.chats_select_prompt_title
import io.whowrites.shared.resources.chats_summary
import io.whowrites.shared.resources.chats_title
import io.whowrites.ui.components.ChatCard
import io.whowrites.ui.components.CoreErrorCard
import io.whowrites.ui.components.EmptyStateView
import io.whowrites.ui.components.GroupedCardRow
import io.whowrites.ui.components.SectionHeader
import io.whowrites.ui.components.WwFilterChip
import io.whowrites.ui.components.WwSearchField
import io.whowrites.ui.components.groupRowPosition
import io.whowrites.ui.theme.CardOutline
import io.whowrites.ui.theme.Dimens
import io.whowrites.ui.theme.EspressoText
import io.whowrites.ui.theme.KahvePrimary
import io.whowrites.ui.theme.LatteSurfaceVariant
import io.whowrites.ui.theme.MutedText
import io.whowrites.ui.theme.OnPrimaryCream
import io.whowrites.ui.theme.SecondaryText
import io.whowrites.ui.theme.SutBackground
import io.whowrites.ui.theme.SwitchOffBorder
import io.whowrites.ui.theme.SwitchOffThumb
import io.whowrites.ui.theme.SwitchOffTrack
import io.whowrites.viewmodel.ChatsSegment
import io.whowrites.viewmodel.ChatsUiState
import io.whowrites.viewmodel.ModeSource
import io.whowrites.viewmodel.ResolvedRuleMode
import io.whowrites.viewmodel.RuleStoreState
import org.jetbrains.compose.resources.stringResource

/**
 * Sohbetler (Rehber) tab (`Sohbetler.dc.html` + DESIGN v2.2 §K3).
 */
@Composable
fun ChatsScreen(
    uiState: ChatsUiState,
    rulesState: RuleStoreState,
    isDualPane: Boolean,
    screenPadding: Dp,
    searchFocusRequester: FocusRequester,
    searchOpenTick: Int = 0,
    isEnglish: Boolean,
    onSegmentChange: (ChatsSegment) -> Unit,
    onActiveOnlyChange: (Boolean) -> Unit,
    onQueryChange: (String) -> Unit,
    onSelectChat: (ChatSummary) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onSetMode: (ChatSummary, String) -> Unit,
    onClearMode: (ChatSummary) -> Unit,
    onToggleVip: (ChatSummary) -> Unit,
    detailContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (isDualPane) {
        Row(modifier = modifier.fillMaxSize()) {
            ChatsListPane(
                uiState = uiState,
                rulesState = rulesState,
                isCompactLayout = false,
                screenPadding = screenPadding,
                searchFocusRequester = searchFocusRequester,
                searchOpenTick = searchOpenTick,
                isEnglish = isEnglish,
                onSegmentChange = onSegmentChange,
                onActiveOnlyChange = onActiveOnlyChange,
                onQueryChange = onQueryChange,
                onSelectChat = onSelectChat,
                onLoadMore = onLoadMore,
                onRetry = onRetry,
                onSetMode = onSetMode,
                onClearMode = onClearMode,
                onToggleVip = onToggleVip,
                modifier = Modifier
                    .width(Dimens.DualPaneListWidth)
                    .fillMaxHeight(),
            )
            VerticalDivider(color = CardOutline, thickness = Dimens.BorderWidth)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(SutBackground),
            ) {
                if (uiState.selectedChatId != null) {
                    detailContent()
                } else {
                    EmptyStateView(
                        icon = Icons.Rounded.Forum,
                        title = stringResource(Res.string.chats_select_prompt_title),
                        subtitle = stringResource(Res.string.chats_select_prompt_subtitle),
                    )
                }
            }
        }
    } else {
        ChatsListPane(
            uiState = uiState,
            rulesState = rulesState,
            isCompactLayout = true,
            screenPadding = screenPadding,
            searchFocusRequester = searchFocusRequester,
            searchOpenTick = searchOpenTick,
            isEnglish = isEnglish,
            onSegmentChange = onSegmentChange,
            onActiveOnlyChange = onActiveOnlyChange,
            onQueryChange = onQueryChange,
            onSelectChat = onSelectChat,
            onLoadMore = onLoadMore,
            onRetry = onRetry,
            onSetMode = onSetMode,
            onClearMode = onClearMode,
            onToggleVip = onToggleVip,
            modifier = modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun ChatsListPane(
    uiState: ChatsUiState,
    rulesState: RuleStoreState,
    isCompactLayout: Boolean,
    screenPadding: Dp,
    searchFocusRequester: FocusRequester,
    searchOpenTick: Int,
    isEnglish: Boolean,
    onSegmentChange: (ChatsSegment) -> Unit,
    onActiveOnlyChange: (Boolean) -> Unit,
    onQueryChange: (String) -> Unit,
    onSelectChat: (ChatSummary) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onSetMode: (ChatSummary, String) -> Unit,
    onClearMode: (ChatSummary) -> Unit,
    onToggleVip: (ChatSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val headerHorizontal = if (isCompactLayout) Dimens.ScreenHeaderPaddingMobile else screenPadding
    var searchExpanded by remember { mutableStateOf(uiState.query.isNotEmpty()) }

    LaunchedEffect(searchOpenTick) {
        if (searchOpenTick > 0) {
            searchExpanded = true
        }
    }
    LaunchedEffect(searchExpanded, searchOpenTick) {
        if (searchExpanded) {
            runCatching { searchFocusRequester.requestFocus() }
        }
    }

    val shouldLoadMore by remember(uiState.items.size, uiState.hasMore, uiState.isLoadingMore) {
        derivedStateOf {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val total = listState.layoutInfo.totalItemsCount
            uiState.hasMore && !uiState.isLoadingMore && total > 0 && lastVisible >= total - 5
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) onLoadMore()
    }

    Column(
        modifier = modifier.background(SutBackground),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = headerHorizontal),
        ) {
            Spacer(modifier = Modifier.height(Dimens.Space20))

            // Header row (`Sohbetler.dc.html` lines 22-27)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(Res.string.chats_title),
                        style = MaterialTheme.typography.displaySmall,
                        color = EspressoText,
                    )
                    Text(
                        text = stringResource(
                            if (uiState.activeOnly) Res.string.chats_summary else Res.string.chats_all_summary,
                            uiState.activePeopleCount,
                            uiState.activeGroupCount,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MutedText,
                    )
                }

                Box(
                    modifier = Modifier
                        .size(Dimens.MinTouchTarget)
                        .clip(CircleShape)
                        .background(LatteSurfaceVariant)
                        .clickable {
                            if (searchExpanded) {
                                if (uiState.query.isNotEmpty()) onQueryChange("")
                                searchExpanded = false
                            } else {
                                searchExpanded = true
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (searchExpanded) Icons.Rounded.Close else Icons.Rounded.Search,
                        contentDescription = stringResource(
                            if (searchExpanded) Res.string.action_close else Res.string.chats_search_cd,
                        ),
                        tint = SecondaryText,
                        modifier = Modifier.size(Dimens.IconSearch),
                    )
                }
            }

            AnimatedVisibility(visible = searchExpanded || uiState.query.isNotEmpty()) {
                Column {
                    Spacer(modifier = Modifier.height(Dimens.Space12))
                    WwSearchField(
                        value = uiState.query,
                        onValueChange = onQueryChange,
                        focusRequester = searchFocusRequester,
                    )
                }
            }

            Spacer(modifier = Modifier.height(Dimens.Space12))

            // Counted chips + "Yalnız yazanlar" switch (`Sohbetler.dc.html` + §K3)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
            ) {
                WwFilterChip(
                    label = stringResource(Res.string.chats_chip_people_count, uiState.activePeopleCount),
                    selected = uiState.segment == ChatsSegment.PEOPLE,
                    onClick = { onSegmentChange(ChatsSegment.PEOPLE) },
                )
                WwFilterChip(
                    label = stringResource(Res.string.chats_chip_groups_count, uiState.activeGroupCount),
                    selected = uiState.segment == ChatsSegment.GROUPS,
                    onClick = { onSegmentChange(ChatsSegment.GROUPS) },
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = stringResource(Res.string.chats_active_only),
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedText,
                    maxLines = 1,
                )
                Switch(
                    checked = uiState.activeOnly,
                    onCheckedChange = onActiveOnlyChange,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = OnPrimaryCream,
                        checkedTrackColor = KahvePrimary,
                        checkedBorderColor = KahvePrimary,
                        uncheckedThumbColor = SwitchOffThumb,
                        uncheckedTrackColor = SwitchOffTrack,
                        uncheckedBorderColor = SwitchOffBorder,
                    ),
                )
            }

            Spacer(modifier = Modifier.height(Dimens.Space6))
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = screenPadding),
        ) {
            val errorMsg = uiState.error ?: rulesState.error
            if (errorMsg != null) {
                CoreErrorCard(
                    message = errorMsg,
                    onRetry = onRetry,
                    modifier = Modifier.padding(bottom = Dimens.Space12),
                )
            }

            when {
                uiState.isLoading && uiState.items.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = KahvePrimary)
                    }
                }
                uiState.items.isEmpty() && errorMsg == null -> {
                    EmptyStateView(
                        icon = Icons.Rounded.Forum,
                        title = stringResource(Res.string.chats_empty_title),
                        subtitle = stringResource(
                            if (uiState.activeOnly && uiState.query.isBlank()) {
                                Res.string.chats_empty_active_subtitle
                            } else {
                                Res.string.chats_empty_all_subtitle
                            },
                        ),
                    )
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = Dimens.Space24),
                    ) {
                        item(key = "section_header") {
                            SectionHeader(
                                title = stringResource(
                                    if (uiState.segment == ChatsSegment.PEOPLE) {
                                        Res.string.chats_section_people
                                    } else {
                                        Res.string.chats_section_groups
                                    },
                                ),
                                isEnglish = isEnglish,
                            )
                        }

                        itemsIndexed(
                            items = uiState.items,
                            key = { _, chat -> chat.id },
                        ) { index, chat ->
                            val resolvedFromStore = rulesState.resolve(
                                groupId = if (chat.isGroup) chat.id else "",
                                contactId = if (chat.isGroup) "" else chat.id,
                                isGroupChat = chat.isGroup,
                            )
                            val resolved = if (!rulesState.isLoaded && !resolvedFromStore.hasOwnRule && !chat.mode.isNullOrBlank()) {
                                ResolvedRuleMode(
                                    selectedMode = chat.mode,
                                    hasOwnRule = true,
                                    source = ModeSource.OWN_RULE,
                                    vip = chat.vip,
                                    rule = null,
                                )
                            } else {
                                resolvedFromStore
                            }

                            GroupedCardRow(
                                position = groupRowPosition(index, uiState.items.size),
                                dividerStartIndent = 74.dp,
                                modifier = Modifier.animateItem(),
                            ) {
                                ChatCard(
                                    chat = chat,
                                    resolved = resolved,
                                    nowMs = uiState.nowMs,
                                    selected = chat.id == uiState.selectedChatId,
                                    isEnglish = isEnglish,
                                    onClick = { onSelectChat(chat) },
                                    onSetMode = { onSetMode(chat, it) },
                                    onClearMode = { onClearMode(chat) },
                                    onToggleVip = { onToggleVip(chat) },
                                )
                            }
                        }

                        if (uiState.isLoadingMore) {
                            item(key = "loading_more") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(Dimens.Space16),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    CircularProgressIndicator(color = KahvePrimary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
