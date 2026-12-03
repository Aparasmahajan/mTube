package com.utube.feature.channel

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.utube.core.extractor.model.ChannelDetails
import com.utube.core.ui.component.Avatar
import com.utube.core.ui.component.ChannelName
import com.utube.core.ui.component.ErrorState
import com.utube.core.ui.component.LoadingState
import com.utube.core.ui.component.OnNearEnd
import com.utube.core.ui.component.PagingFooter
import com.utube.core.ui.component.SubscribeButton
import com.utube.core.ui.component.VideoCard
import com.utube.core.ui.format.subscribersText

@Composable
internal fun ChannelScreen(
    onVideoClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ChannelViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val subscribed by viewModel.isSubscribed.collectAsStateWithLifecycle()

    when (val current = state) {
        ChannelUiState.Loading -> LoadingState(modifier)
        is ChannelUiState.Error -> ErrorState(current.error, onRetry = viewModel::retry, modifier = modifier)
        is ChannelUiState.Ready -> {
            val listState = rememberLazyListState()
            listState.OnNearEnd(onNearEnd = viewModel::loadMore)
            LazyColumn(state = listState, modifier = modifier.fillMaxSize()) {
                item(key = "header") {
                    ChannelHeader(current.channel, subscribed, onToggleSubscription = viewModel::toggleSubscription)
                }
                item(key = "tab") {
                    Column {
                        Text(
                            stringResource(R.string.feature_channel_videos),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
                items(current.videos, key = { it.id }) { video ->
                    // Every video here is from this channel: tapping the avatar would reopen this page.
                    VideoCard(video, onClick = { onVideoClick(video.id) })
                }
                if (current.nextPage != null || current.loadMoreError != null) {
                    item(key = "footer") {
                        PagingFooter(current.isLoadingMore, current.loadMoreError, onRetry = viewModel::loadMore)
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelHeader(channel: ChannelDetails, subscribed: Boolean, onToggleSubscription: () -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        val banner = channel.banners.maxByOrNull { it.width }?.url
        if (banner != null) {
            AsyncImage(
                model = banner,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .padding(top = 8.dp)
                    .fillMaxWidth()
                    .aspectRatio(6.2f)
                    .clip(RoundedCornerShape(12.dp)),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(16.dp)) {
            Avatar(channel.avatars, Modifier.size(72.dp), name = channel.name)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                ChannelName(channel.name, channel.isVerified, MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), MaterialTheme.colorScheme.onSurface)
                channel.subscriberCount?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(subscribersText(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        channel.description?.let { description ->
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (expanded) Int.MAX_VALUE else 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 16.dp),
            )
        }
        SubscribeButton(
            subscribed = subscribed,
            onClick = onToggleSubscription,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        )
    }
}
