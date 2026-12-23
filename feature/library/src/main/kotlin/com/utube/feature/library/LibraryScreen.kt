package com.utube.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utube.core.data.model.HistoryEntry
import com.utube.core.data.model.Playlist
import com.utube.core.extractor.model.Thumbnail
import com.utube.core.ui.component.PillButton
import com.utube.core.ui.component.VideoThumbnail

/** YouTube's "You" page: a History shelf, a Playlists shelf, then Downloads. */
@Composable
internal fun LibraryScreen(
    onVideoClick: (String) -> Unit,
    onHistoryClick: () -> Unit,
    onPlaylistClick: (Long) -> Unit,
    onDownloadsClick: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val recent by viewModel.recent.collectAsStateWithLifecycle()
    val playlists by viewModel.playlistList.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }

    LazyColumn(modifier.fillMaxSize()) {
        item(key = "history-header") {
            ShelfHeader(stringResource(R.string.feature_library_history)) {
                PillButton(onClick = onHistoryClick) {
                    Text(
                        stringResource(R.string.feature_library_view_all),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }
        item(key = "history") {
            val entries = recent.orEmpty()
            if (recent != null && entries.isEmpty()) {
                Text(
                    stringResource(R.string.feature_library_history_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            } else {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(entries, key = { it.video.videoId }) { entry -> HistoryTile(entry, onClick = { onVideoClick(entry.video.videoId) }) }
                }
            }
        }
        item(key = "playlists-header") {
            ShelfHeader(stringResource(R.string.feature_library_playlists)) {
                IconButton(onClick = { creating = true }) {
                    Icon(Icons.Filled.Add, stringResource(R.string.feature_library_new_playlist))
                }
            }
        }
        item(key = "playlists") {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(playlists, key = { it.id }) { playlist -> PlaylistTile(playlist, onClick = { onPlaylistClick(playlist.id) }) }
            }
        }
        item(key = "rows") {
            Column(Modifier.padding(top = 16.dp)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.feature_library_downloads)) },
                    leadingContent = { Icon(Icons.Outlined.Download, contentDescription = null) },
                    modifier = Modifier.clickable(onClick = onDownloadsClick),
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.feature_library_history)) },
                    leadingContent = { Icon(Icons.Outlined.History, contentDescription = null) },
                    modifier = Modifier.clickable(onClick = onHistoryClick),
                )
            }
        }
    }

    if (creating) {
        NameDialog(
            title = stringResource(R.string.feature_library_new_playlist),
            initial = "",
            onConfirm = {
                viewModel.createPlaylist(it)
                creating = false
            },
            onDismiss = { creating = false },
        )
    }
}

@Composable
private fun ShelfHeader(title: String, action: @Composable () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 8.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        action()
    }
}

@Composable
private fun HistoryTile(entry: HistoryEntry, onClick: () -> Unit) {
    Column(
        Modifier
            .width(160.dp)
            .clickable(onClick = onClick),
    ) {
        VideoThumbnail(
            thumbnails = listOfNotNull(entry.video.thumbnailUrl).map { Thumbnail(it, 0, 0) },
            durationSeconds = entry.video.durationSeconds,
            isLive = false,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(8.dp),
            videoId = entry.video.videoId,
        )
        Text(
            entry.video.title,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
        entry.video.channelName?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
internal fun PlaylistTile(playlist: Playlist, onClick: () -> Unit) {
    Column(
        Modifier
            .width(160.dp)
            .clickable(onClick = onClick),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            VideoThumbnail(
                thumbnails = listOfNotNull(playlist.thumbnailUrl).map { Thumbnail(it, 0, 0) },
                durationSeconds = null,
                isLive = false,
                modifier = Modifier.fillMaxWidth(),
            )
            // YouTube's count strip on the thumbnail's right side.
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(64.dp)
                    .background(Color.Black.copy(alpha = 0.7f)),
            ) {
                Text(playlist.videoCount.toString(), color = Color.White, style = MaterialTheme.typography.titleSmall)
                Icon(
                    when {
                        playlist.isWatchLater -> Icons.Outlined.WatchLater
                        playlist.isLiked -> Icons.Outlined.ThumbUp
                        else -> Icons.AutoMirrored.Outlined.PlaylistPlay
                    },
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Text(
            playlistName(playlist),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(
            pluralStringResource(R.plurals.feature_library_video_count, playlist.videoCount, playlist.videoCount),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The built-in playlists' stored names are English; show the localized ones. */
@Composable
internal fun playlistName(playlist: Playlist): String =
    when {
        playlist.isWatchLater -> stringResource(R.string.feature_library_watch_later)
        playlist.isLiked -> stringResource(R.string.feature_library_liked)
        else -> playlist.name
    }

@Composable
internal fun NameDialog(title: String, initial: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                label = { Text(stringResource(R.string.feature_library_playlist_name)) },
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text) }, enabled = text.isNotBlank()) {
                Text(stringResource(R.string.feature_library_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}
