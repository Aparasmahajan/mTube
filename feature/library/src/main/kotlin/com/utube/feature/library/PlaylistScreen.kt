package com.utube.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utube.core.data.model.toSummary
import com.utube.core.extractor.model.Thumbnail
import com.utube.core.ui.component.ErrorState
import com.utube.core.ui.component.LoadingState
import com.utube.core.ui.component.OnNearEnd
import com.utube.core.ui.component.PagingFooter
import com.utube.core.ui.component.PillButton
import com.utube.core.ui.component.VideoListItem
import com.utube.core.ui.component.VideoThumbnail
import com.utube.core.ui.format.videoCountText

@Composable
internal fun PlaylistScreen(
    onVideoClick: (String) -> Unit,
    onDeleted: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PlaylistViewModel = hiltViewModel(),
) {
    val playlist by viewModel.playlist.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    var renaming by remember { mutableStateOf(false) }
    var deleted by remember { mutableStateOf(false) }
    LaunchedEffect(deleted) { if (deleted) onDeleted() }

    val current = playlist
    val list = items
    if (current == null || list == null) {
        LoadingState(modifier)
        return
    }
    LazyColumn(modifier.fillMaxSize()) {
        item(key = "header") {
            PlaylistHeader(
                title = playlistName(current),
                subtitle = pluralStringResource(R.plurals.feature_library_video_count, current.videoCount, current.videoCount),
                thumbnailUrl = current.thumbnailUrl,
                onPlay = list.firstOrNull()?.let { first -> { onVideoClick(first.video.videoId) } },
                actions = {
                    if (!current.isWatchLater) {
                        IconButton(onClick = { renaming = true }) { Icon(Icons.Outlined.Edit, stringResource(R.string.feature_library_rename)) }
                        IconButton(onClick = {
                            viewModel.delete()
                            deleted = true
                        }) { Icon(Icons.Outlined.Delete, stringResource(R.string.feature_library_delete_playlist)) }
                    }
                },
            )
        }
        if (list.isEmpty()) {
            item(key = "empty") {
                Text(
                    stringResource(R.string.feature_library_playlist_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
        items(list, key = { it.video.videoId }) { item ->
            RowWithMenu(onRemove = { viewModel.remove(item.video.videoId) }, removeLabel = stringResource(R.string.feature_library_remove_from_playlist, playlistName(current))) {
                VideoListItem(item.video.toSummary(), onClick = { onVideoClick(item.video.videoId) }, modifier = Modifier.weight(1f))
            }
        }
    }
    if (renaming) {
        NameDialog(
            title = stringResource(R.string.feature_library_rename),
            initial = current.name,
            onConfirm = {
                viewModel.rename(it)
                renaming = false
            },
            onDismiss = { renaming = false },
        )
    }
}

@Composable
internal fun YoutubePlaylistScreen(
    onVideoClick: (String) -> Unit,
    onChannelClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: YoutubePlaylistViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    when (val current = state) {
        YoutubePlaylistUiState.Loading -> LoadingState(modifier)
        is YoutubePlaylistUiState.Error -> ErrorState(current.error, onRetry = viewModel::retry, modifier = modifier)
        is YoutubePlaylistUiState.Ready -> {
            val listState = rememberLazyListState()
            listState.OnNearEnd(onNearEnd = viewModel::loadMore)
            LazyColumn(state = listState, modifier = modifier.fillMaxSize()) {
                item(key = "header") {
                    PlaylistHeader(
                        title = current.playlist.title,
                        subtitle = listOfNotNull(current.playlist.uploaderName, current.playlist.videoCount?.let { videoCountText(it) }).joinToString(" · "),
                        thumbnailUrl = current.playlist.thumbnails.maxByOrNull { it.width }?.url,
                        onPlay = current.videos.firstOrNull()?.let { first -> { onVideoClick(first.id) } },
                        actions = {},
                    )
                }
                items(current.videos, key = { it.id }) { video ->
                    VideoListItem(video, onClick = { onVideoClick(video.id) })
                }
                if (current.nextPage != null || current.loadMoreError != null) {
                    item(key = "footer") { PagingFooter(current.isLoadingMore, current.loadMoreError, onRetry = viewModel::loadMore) }
                }
            }
        }
    }
}

/** YouTube's playlist header: big thumbnail over a blurred-color backdrop, title, count, Play all. */
@Composable
private fun PlaylistHeader(
    title: String,
    subtitle: String,
    thumbnailUrl: String?,
    onPlay: (() -> Unit)?,
    actions: @Composable () -> Unit,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.background))),
    ) {
        Column(Modifier.padding(16.dp)) {
            VideoThumbnail(
                thumbnails = listOfNotNull(thumbnailUrl).map { Thumbnail(it, 0, 0) },
                durationSeconds = null,
                isLive = false,
                modifier = Modifier.fillMaxWidth(),
                minWidth = 720,
                shape = RoundedCornerShape(12.dp),
            )
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                actions()
            }
            if (onPlay != null) {
                PillButton(onClick = onPlay, inverted = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(vertical = 8.dp),
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.feature_library_play_all), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}
