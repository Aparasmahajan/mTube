package com.utube.feature.subscriptions

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utube.core.data.model.Subscription
import com.utube.core.extractor.model.Thumbnail
import com.utube.core.extractor.model.VideoSummary
import com.utube.core.ui.component.Avatar
import com.utube.core.ui.component.LoadingState
import com.utube.core.ui.component.PillButton
import com.utube.core.ui.component.ShortsShelf
import com.utube.core.ui.component.ToTopOrRefresh
import com.utube.core.ui.component.VideoCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SubscriptionsScreen(
    onVideoClick: (String) -> Unit,
    onShortClick: (String) -> Unit,
    onChannelClick: (String) -> Unit,
    onImport: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SubscriptionsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    when {
        state.isLoading -> LoadingState(modifier)
        state.channels.isEmpty() -> EmptySubscriptions(onImport, modifier)
        else -> Column(modifier.fillMaxSize()) {
            ChannelStrip(state.channels, state.selectedChannel, onSelect = viewModel::select, onAll = { viewModel.select(null) })
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            PullToRefreshBox(isRefreshing = state.isRefreshing, onRefresh = viewModel::refresh, modifier = Modifier.fillMaxSize()) {
                val listState = rememberLazyListState()
                listState.ToTopOrRefresh(viewModel::refresh)
                LazyColumn(Modifier.fillMaxSize(), state = listState) {
                    if (state.selectedChannel != null) {
                        item(key = "channel") {
                            TextButton(
                                onClick = { onChannelClick(state.selectedChannel!!) },
                                modifier = Modifier.padding(horizontal = 4.dp),
                            ) { Text(stringResource(R.string.feature_subscriptions_view_channel)) }
                        }
                    }
                    if (state.videos.isEmpty() && state.shorts.isEmpty() && !state.isRefreshing) {
                        item(key = "empty") {
                            Text(
                                stringResource(R.string.feature_subscriptions_no_videos),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxSize().padding(32.dp),
                            )
                        }
                    }
                    videos(state.videos.take(VIDEOS_ABOVE_SHORTS), onVideoClick, onChannelClick)
                    if (state.shorts.isNotEmpty()) {
                        item(key = "shorts", contentType = "shorts") { ShortsShelf(state.shorts, onShortClick) }
                    }
                    videos(state.videos.drop(VIDEOS_ABOVE_SHORTS), onVideoClick, onChannelClick)
                }
            }
        }
    }
}

private const val VIDEOS_ABOVE_SHORTS = 3

private fun LazyListScope.videos(videos: List<VideoSummary>, onVideoClick: (String) -> Unit, onChannelClick: (String) -> Unit) {
    items(videos, key = { it.id }, contentType = { "video" }) { video ->
        VideoCard(video, onClick = { onVideoClick(video.id) }, onChannelClick = onChannelClick)
    }
}

/** The avatar row at the top of YouTube's Subscriptions tab; tapping one narrows the feed. */
@Composable
private fun ChannelStrip(
    channels: List<Subscription>,
    selected: String?,
    onSelect: (String) -> Unit,
    onAll: () -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(channels, key = { it.channelId }) { channel ->
            val dimmed = selected != null && selected != channel.channelId
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(72.dp)
                    .clickable { onSelect(channel.channelId) }
                    .alpha(if (dimmed) 0.4f else 1f)
                    .padding(vertical = 4.dp),
            ) {
                Avatar(listOfNotNull(channel.avatarUrl).map { Thumbnail(it, 0, 0) }, Modifier.size(56.dp), name = channel.name)
                Text(
                    channel.name,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = if (selected == channel.channelId) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        item(key = "all") {
            TextButton(onClick = onAll) {
                Text(stringResource(R.string.feature_subscriptions_all), fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun EmptySubscriptions(onImport: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxSize()
            .padding(32.dp),
    ) {
        androidx.compose.material3.Icon(Icons.Outlined.Subscriptions, contentDescription = null, modifier = Modifier.size(64.dp))
        Text(
            stringResource(R.string.feature_subscriptions_empty_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 16.dp),
        )
        Text(
            stringResource(R.string.feature_subscriptions_empty_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
        )
        PillButton(onClick = onImport) {
            Text(
                stringResource(R.string.feature_subscriptions_import),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }
}
