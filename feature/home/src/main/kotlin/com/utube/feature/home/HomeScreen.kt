package com.utube.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utube.core.extractor.model.FeedKind
import com.utube.core.extractor.model.VideoSummary
import com.utube.core.ui.component.CategoryChip
import com.utube.core.ui.component.ErrorState
import com.utube.core.ui.component.FeedSkeleton
import com.utube.core.ui.component.LocalPlayerInUse
import com.utube.core.ui.component.MessageState
import com.utube.core.ui.component.OnNearEnd
import com.utube.core.ui.component.PagingFooter
import com.utube.core.ui.component.ShortsShelf
import com.utube.core.ui.component.ToTopOrRefresh
import com.utube.core.ui.component.VideoCard
import com.utube.core.ui.theme.UTubeTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
internal fun HomeScreen(
    onVideoClick: (String) -> Unit,
    onChannelClick: (String) -> Unit,
    onShortClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = hiltViewModel(),
    previews: HomePreviewViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val preview by previews.preview.collectAsStateWithLifecycle()
    var isOnScreen by remember { mutableStateOf(false) }
    LifecycleStartEffect(previews) {
        isOnScreen = true
        onStopOrDispose {
            isOnScreen = false
            previews.release()
        }
    }
    HomeContent(
        state = state,
        onSelectFeed = viewModel::select,
        onRefresh = viewModel::refresh,
        onLoadMore = viewModel::loadMore,
        onVideoClick = onVideoClick,
        onChannelClick = onChannelClick,
        onShortClick = onShortClick,
        onShown = viewModel::onShown,
        preview = preview,
        onRest = previews::rest,
        canPreview = isOnScreen && !LocalPlayerInUse.current,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeContent(
    state: HomeUiState,
    onSelectFeed: (HomeFeed) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onVideoClick: (String) -> Unit,
    onChannelClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    onShortClick: (String) -> Unit = {},
    onShown: (List<String>) -> Unit = {},
    preview: HomePreview? = null,
    onRest: (String?) -> Unit = {},
    canPreview: Boolean = false,
) {
    // Nothing to rest on while loading or after an error; a list that's there reports for itself.
    val hasList = (state.content as? FeedContent.Loaded)?.videos?.isNotEmpty() == true
    LaunchedEffect(hasList) { if (!hasList) onRest(null) }
    Column(modifier.fillMaxSize()) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(state.feeds) { feed ->
                CategoryChip(
                    label = feed.label(),
                    selected = feed == state.selected,
                    onClick = { onSelectFeed(feed) },
                )
            }
        }

        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            when (val content = state.content) {
                FeedContent.Loading -> FeedSkeleton()
                is FeedContent.Error -> ErrorState(content.error, onRetry = onRefresh)
                is FeedContent.Loaded -> if (content.videos.isEmpty()) {
                    val message = if (state.selected == HomeFeed.ForYou) R.string.feature_home_for_you_empty else R.string.feature_home_empty
                    MessageState(stringResource(message), icon = Icons.Outlined.VideoLibrary, onRetry = onRefresh)
                } else {
                    FeedList(
                        content, state.shorts, onLoadMore, onVideoClick, onChannelClick, onShortClick, onShown, state.selected,
                        state.isRefreshing, onRefresh, preview, onRest, canPreview,
                    )
                }
            }
        }
    }
}

@Composable
private fun FeedList(
    content: FeedContent.Loaded,
    shorts: List<VideoSummary>,
    onLoadMore: () -> Unit,
    onVideoClick: (String) -> Unit,
    onChannelClick: (String) -> Unit,
    onShortClick: (String) -> Unit,
    onShown: (List<String>) -> Unit,
    feed: HomeFeed,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    preview: HomePreview?,
    onRest: (String?) -> Unit,
    canPreview: Boolean,
) {
    // One list state per feed, so switching chips doesn't carry the scroll position over.
    val listState = key(feed) { rememberLazyListState() }
    if (content.hasMore) listState.OnNearEnd(onNearEnd = onLoadMore)
    listState.ToTopOrRefresh(onRefresh)
    listState.OnRest(enabled = canPreview, onRest)
    // New videos start at the top, even if the one that was first is further down now.
    var wasRefreshing by remember { mutableStateOf(false) }
    LaunchedEffect(isRefreshing) {
        if (wasRefreshing && !isRefreshing) listState.scrollToItem(0)
        wasRefreshing = isRefreshing
    }

    val shelves = if (feed is HomeFeed.Public) emptyList() else shorts.chunked(SHORTS_PER_SHELF).filter { it.size == SHORTS_PER_SHELF }
    listState.OnItemsShown { keys ->
        // A shelf stands for all of its Shorts.
        onShown(keys.flatMap { key -> shelves.firstOrNull { shelfKey(it) == key }?.map(VideoSummary::id) ?: listOf(key) })
    }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
        content.videos.forEachIndexed { index, video ->
            item(key = video.id, contentType = VIDEO) {
                val playing = preview?.takeIf { it.videoId == video.id }
                VideoCard(
                    video,
                    onClick = { onVideoClick(video.id) },
                    onChannelClick = onChannelClick,
                    showActions = true,
                    overThumbnail = if (playing == null) null else ({ PreviewSurface(playing.player) }),
                    modifier = Modifier.animateItem(),
                )
            }
            shelves.getOrNull(shelfAfter(index))?.let { shelf ->
                item(key = shelfKey(shelf), contentType = "shorts") { ShortsShelf(shelf, onShortClick) }
            }
        }
        if (content.isLoadingMore || content.loadMoreError != null) {
            item(key = "footer") {
                PagingFooter(content.isLoadingMore, content.loadMoreError, onRetry = onLoadMore)
            }
        }
    }
}

private const val SHORTS_PER_SHELF = 4

private fun shelfKey(shelf: List<VideoSummary>) = "shorts-${shelf.first().id}"
private const val FIRST_SHELF_AFTER = 3
private const val SHELF_EVERY = 8

/** Which Shorts shelf follows the video at [index]: after the third, then every eighth; -1 for none. */
internal fun shelfAfter(index: Int): Int {
    val past = index + 1 - FIRST_SHELF_AFTER
    return if (past >= 0 && past % SHELF_EVERY == 0) past / SHELF_EVERY else -1
}

/** Reports the videos and shelves on screen once the list rests on them for a moment (not ones flung past). */
@Composable
private fun LazyListState.OnItemsShown(onShown: (List<String>) -> Unit) {
    val callback by rememberUpdatedState(onShown)
    LaunchedEffect(this) {
        snapshotFlow { layoutInfo.visibleItemsInfo.filter { it.contentType != null }.map { it.key as String } }
            .distinctUntilChanged()
            .collectLatest { ids ->
                delay(SHOWN_AFTER_MS)
                callback(ids)
            }
    }
}

private const val SHOWN_AFTER_MS = 700L

@Composable
private fun HomeFeed.label(): String = when (this) {
    is HomeFeed.Personal -> label
    HomeFeed.ForYou -> stringResource(R.string.feature_home_feed_for_you)
    is HomeFeed.Public -> stringResource(kind.labelRes())
}

private fun FeedKind.labelRes(): Int = when (this) {
    FeedKind.GAMING -> R.string.feature_home_feed_gaming
    FeedKind.PODCASTS -> R.string.feature_home_feed_podcasts
    FeedKind.LIVE -> R.string.feature_home_feed_live
    FeedKind.MUSIC -> R.string.feature_home_feed_music
    FeedKind.MOVIES -> R.string.feature_home_feed_movies
}

@Preview(showBackground = true)
@Composable
private fun HomeContentPreview() {
    UTubeTheme {
        HomeContent(
            state = HomeUiState(contents = mapOf(HomeFeed.ForYou to FeedContent.Loaded(emptyList(), null))),
            onSelectFeed = {}, onRefresh = {}, onLoadMore = {}, onVideoClick = {}, onChannelClick = {},
        )
    }
}
