package com.utube.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utube.core.extractor.model.FeedKind
import com.utube.core.extractor.model.VideoSummary
import com.utube.core.ui.component.CategoryChip
import com.utube.core.ui.component.ErrorState
import com.utube.core.ui.component.LoadingState
import com.utube.core.ui.component.MessageState
import com.utube.core.ui.component.OnNearEnd
import com.utube.core.ui.component.PagingFooter
import com.utube.core.ui.component.VideoCard
import com.utube.core.ui.theme.UTubeTheme

@Composable
internal fun HomeScreen(
    onVideoClick: (String) -> Unit,
    onChannelClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    HomeContent(
        state = state,
        onSelectFeed = viewModel::select,
        onRefresh = viewModel::refresh,
        onLoadMore = viewModel::loadMore,
        onVideoClick = onVideoClick,
        onChannelClick = onChannelClick,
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
) {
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
                FeedContent.Loading -> LoadingState()
                is FeedContent.Error -> ErrorState(content.error, onRetry = onRefresh)
                is FeedContent.Loaded -> if (content.videos.isEmpty()) {
                    val message = if (state.selected == HomeFeed.ForYou) R.string.feature_home_for_you_empty else R.string.feature_home_empty
                    MessageState(stringResource(message), icon = Icons.Outlined.VideoLibrary, onRetry = onRefresh)
                } else {
                    FeedList(content, onLoadMore, onVideoClick, onChannelClick, state.selected)
                }
            }
        }
    }
}

@Composable
private fun FeedList(
    content: FeedContent.Loaded,
    onLoadMore: () -> Unit,
    onVideoClick: (String) -> Unit,
    onChannelClick: (String) -> Unit,
    feed: HomeFeed,
) {
    // One list state per feed, so switching chips doesn't carry the scroll position over.
    val listState = key(feed) { rememberLazyListState() }
    if (content.nextPage != null) listState.OnNearEnd(onNearEnd = onLoadMore)

    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
        items(content.videos, key = VideoSummary::id) { video ->
            VideoCard(video, onClick = { onVideoClick(video.id) }, onChannelClick = onChannelClick)
        }
        if (content.isLoadingMore || content.loadMoreError != null) {
            item(key = "footer") {
                PagingFooter(content.isLoadingMore, content.loadMoreError, onRetry = onLoadMore)
            }
        }
    }
}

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
