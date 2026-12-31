package com.utube.feature.albumsartists

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.DownloadForOffline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.utube.core.download.Download
import com.utube.core.download.DownloadState
import com.utube.core.ui.component.LoadingState
import com.utube.core.ui.component.MessageState
import com.utube.core.ui.format.formatDuration

/** Downloaded songs, which play without a connection. */
@Composable
internal fun MusicDownloadsScreen(
    modifier: Modifier = Modifier,
    viewModel: MusicDownloadsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    when {
        state.isLoading -> LoadingState(modifier)
        state.downloads.isEmpty() -> MessageState(
            stringResource(R.string.feature_music_library_empty),
            modifier,
            icon = Icons.Outlined.DownloadForOffline,
        )
        else -> LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(stringResource(R.string.feature_music_library_downloads), style = MaterialTheme.typography.titleLarge)
                    Text(
                        pluralStringResource(R.plurals.feature_music_library_saved, state.saved.size, state.saved.size),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // Older phones keep them inside the app.
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        Text(
                            stringResource(R.string.feature_music_library_downloads_where),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    if (state.saved.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp)) {
                            Button(
                                onClick = { viewModel.playAll(shuffle = false) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.onSurface,
                                    contentColor = MaterialTheme.colorScheme.surface,
                                ),
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                                Text(stringResource(R.string.feature_music_play), modifier = Modifier.padding(start = 6.dp))
                            }
                            OutlinedButton(onClick = { viewModel.playAll(shuffle = true) }) {
                                Icon(Icons.Outlined.Shuffle, contentDescription = null, modifier = Modifier.size(20.dp))
                                Text(stringResource(R.string.feature_music_shuffle), modifier = Modifier.padding(start = 6.dp))
                            }
                        }
                    }
                }
            }
            items(state.downloads, key = { it.videoId }) { download ->
                DownloadRow(
                    download,
                    onClick = { viewModel.play(download) },
                    onRetry = { viewModel.retry(download.videoId) },
                    onRemove = { viewModel.remove(download.videoId) },
                )
            }
        }
    }
}

@Composable
private fun DownloadRow(download: Download, onClick: () -> Unit, onRetry: () -> Unit, onRemove: () -> Unit) {
    val isSaved = download.state == DownloadState.DONE
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = isSaved, onClick = onClick)
            .padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
    ) {
        AsyncImage(
            model = download.artworkPath?.let { "file://$it" } ?: download.thumbnailUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Column(
            Modifier
                .weight(1f)
                .padding(horizontal = 16.dp),
        ) {
            Text(download.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val detail = when (download.state) {
                DownloadState.DONE -> listOfNotNull(
                    download.channelName.ifBlank { null },
                    download.durationSeconds?.let(::formatDuration),
                ).joinToString(" • ")
                DownloadState.QUEUED -> stringResource(R.string.feature_music_library_waiting)
                DownloadState.RUNNING -> stringResource(R.string.feature_music_library_downloading)
                DownloadState.FAILED -> download.error ?: stringResource(R.string.feature_music_library_failed)
            }
            Text(
                detail,
                style = MaterialTheme.typography.bodyMedium,
                color = if (download.state == DownloadState.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        when (download.state) {
            DownloadState.QUEUED, DownloadState.RUNNING -> {
                val fraction = download.progress
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    if (fraction == null || download.state == DownloadState.QUEUED) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    } else {
                        CircularProgressIndicator(progress = { fraction }, modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                    }
                }
            }
            DownloadState.FAILED -> Icon(
                Icons.Outlined.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            DownloadState.DONE -> Unit
        }
        DownloadMenu(download.state, onRetry, onRemove)
    }
}

@Composable
private fun DownloadMenu(state: DownloadState, onRetry: () -> Unit, onRemove: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Outlined.MoreVert, stringResource(R.string.feature_music_library_options))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (state == DownloadState.FAILED) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.feature_music_library_retry)) },
                    onClick = {
                        open = false
                        onRetry()
                    },
                )
            }
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(
                            if (state == DownloadState.QUEUED || state == DownloadState.RUNNING) {
                                R.string.feature_music_library_cancel
                            } else {
                                R.string.feature_music_library_remove
                            },
                        ),
                    )
                },
                onClick = {
                    open = false
                    onRemove()
                },
            )
        }
    }
}
