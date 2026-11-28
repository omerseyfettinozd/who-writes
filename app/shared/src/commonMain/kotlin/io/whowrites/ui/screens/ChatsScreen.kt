package io.whowrites.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.Dp
import io.whowrites.model.ChatSummary
import io.whowrites.shared.resources.Res
import io.whowrites.shared.resources.chats_active_only
import io.whowrites.shared.resources.chats_empty_active_subtitle
import io.whowrites.shared.resources.chats_empty_all_subtitle
import io.whowrites.shared.resources.chats_empty_title
import io.whowrites.shared.resources.chats_segment_groups
import io.whowrites.shared.resources.chats_segment_people
import io.whowrites.shared.resources.chats_select_prompt_subtitle
import io.whowrites.shared.resources.chats_select_prompt_title
import io.whowrites.shared.resources.chats_summary
import io.whowrites.shared.resources.chats_title
import io.whowrites.ui.components.ChatCard
import io.whowrites.ui.components.CoreErrorCard
import io.whowrites.ui.components.EmptyStateView
import io.whowrites.ui.components.WwFilterChip
import io.whowrites.ui.components.WwSearchField
import io.whowrites.ui.theme.AccentCyan
import io.whowrites.ui.theme.BgMain
import io.whowrites.ui.theme.BgSurfaceAlt
import io.whowrites.ui.theme.Dimens
import io.whowrites.ui.theme.StrokeSubtle
import io.whowrites.ui.theme.TextMuted
import io.whowrites.ui.theme.TextPrimary
import io.whowrites.viewmodel.ChatsSegment
import io.whowrites.viewmodel.ChatsUiState
import io.whowrites.viewmodel.ModeSource
import io.whowrites.viewmodel.ResolvedRuleMode
import io.whowrites.viewmodel.RuleStoreState
import org.jetbrains.compose.resources.stringResource

/**
 * Sohbetler (Rehber) tab, DESIGN v2.1 §C. On wide screens the detail pane ([detailContent]) is
 * shown beside the list; on compact screens selecting a chat navigates to its detail route.
 */
@Composable
fun ChatsScreen(
    uiState: ChatsUiState,
    rulesState: RuleStoreState,
    isDualPane: Boolean,
    screenPadding: Dp,
    searchFocusRequester: FocusRequester,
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
                screenPadding = screenPadding,
                searchFocusRequester = searchFocusRequester,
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
            VerticalDivider(color = StrokeSubtle, thickness = Dimens.BorderWidth)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(BgMain),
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
            screenPadding = screenPadding,
            searchFocusRequester = searchFocusRequester,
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
    screenPadding: Dp,
    searchFocusRequester: FocusRequester,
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
        modifier = modifier
            .background(BgMain)
            .padding(horizontal = screenPadding),
    ) {
        Spacer(modifier = Modifier.height(Dimens.Space16))

        Column(verticalArrangement = Arrangement.spacedBy(Dimens.Space4)) {
            Text(
                text = stringResource(Res.string.chats_title),
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary,
            )
            Text(
                text = stringResource(
                    Res.string.chats_summary,
                    uiState.activePeopleCount,
                    uiState.activeGroupCount,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
        }

        Spacer(modifier = Modifier.height(Dimens.Space12))

        WwSearchField(
            value = uiState.query,
            onValueChange = onQueryChange,
            focusRequester = searchFocusRequester,
        )

        Spacer(modifier = Modifier.height(Dimens.Space10))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
        ) {
            WwFilterChip(
                label = stringResource(Res.string.chats_segment_people),
                selected = uiState.segment == ChatsSegment.PEOPLE,
                onClick = { onSegmentChange(ChatsSegment.PEOPLE) },
            )
            WwFilterChip(
                label = stringResource(Res.string.chats_segment_groups),
                selected = uiState.segment == ChatsSegment.GROUPS,
                onClick = { onSegmentChange(ChatsSegment.GROUPS) },
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = stringResource(Res.string.chats_active_only),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                maxLines = 1,
            )
            Switch(
                checked = uiState.activeOnly,
                onCheckedChange = onActiveOnlyChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = BgMain,
                    checkedTrackColor = AccentCyan,
                    uncheckedThumbColor = TextMuted,
                    uncheckedTrackColor = BgSurfaceAlt,
                    uncheckedBorderColor = StrokeSubtle,
                ),
            )
        }

        Spacer(modifier = Modifier.height(Dimens.Space8))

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
                    CircularProgressIndicator(color = AccentCyan)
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
                    verticalArrangement = Arrangement.spacedBy(Dimens.CardSpacing),
                    contentPadding = PaddingValues(bottom = Dimens.Space24),
                ) {
                    items(items = uiState.items, key = { it.id }) { chat ->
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
                            modifier = Modifier.animateItem(),
                        )
                    }
                    if (uiState.isLoadingMore) {
                        item(key = "loading_more") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(Dimens.Space16),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(color = AccentCyan)
                            }
                        }
                    }
                }
            }
        }
    }
}
