package com.utube.feature.downloads

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.utube.core.download.Download
import com.utube.core.download.DownloadState
import com.utube.core.ui.component.LoadingState
import com.utube.core.ui.component.PlaceholderScreen
import com.utube.core.ui.format.formatDuration
import com.utube.core.ui.theme.BrandRed
import java.util.Locale

@Composable
internal fun DownloadsScreen(
    onVideoClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DownloadsViewModel = hiltViewModel(),
) {
    val items by viewModel.items.collectAsStateWithLifecycle()
    when (val list = items) {
        null -> LoadingState(modifier)
        emptyList<Download>() -> PlaceholderScreen(
            title = stringResource(R.string.feature_downloads_empty_title),
            description = stringResource(R.string.feature_downloads_empty_description),
            icon = Icons.Outlined.Download,
            modifier = modifier,
        )
        else -> LazyColumn(modifier.fillMaxSize()) {
            items(list, key = { it.videoId }) { download ->
                DownloadRow(
                    download = download,
                    onClick = {
                        when (download.state) {
                            DownloadState.DONE -> onVideoClick(download.videoId)
                            DownloadState.FAILED -> viewModel.retry(download.videoId)
                            else -> Unit
                        }
                    },
                    onDelete = { viewModel.delete(download.videoId) },
                )
            }
        }
    }
}

@Composable
private fun DownloadRow(download: Download, onClick: () -> Unit, onDelete: () -> Unit) {
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
    ) {
        Box(
            Modifier
                .width(160.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp)),
        ) {
            AsyncImage(
                model = download.thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (download.isAudioOnly) {
                Icon(
                    Icons.Outlined.Headphones,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            download.durationSeconds?.takeIf { it > 0 }?.let { seconds ->
                Text(
                    formatDuration(seconds),
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .background(Color.Black.copy(alpha = 0.8f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(download.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                download.channelName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Spacer(Modifier.height(4.dp))
            StatusLine(download)
        }
        var menu by remember { mutableStateOf(false) }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Filled.MoreVert, stringResource(R.string.feature_downloads_more))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.feature_downloads_delete)) },
                    onClick = {
                        menu = false
                        onDelete()
                    },
                )
            }
        }
    }
}

@Composable
private fun StatusLine(download: Download) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    when (download.state) {
        DownloadState.DONE -> Text(
            listOfNotNull(download.qualityLabel, download.totalBytes?.let(::formatSize)).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = muted,
        )
        DownloadState.FAILED -> Text(
            stringResource(R.string.feature_downloads_failed),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
        DownloadState.QUEUED, DownloadState.RUNNING -> Column {
            val progress = download.progress
            Text(
                if (download.state == DownloadState.QUEUED) {
                    stringResource(R.string.feature_downloads_waiting)
                } else if (progress != null) {
                    stringResource(R.string.feature_downloads_progress, (progress * 100).toInt())
                } else {
                    stringResource(R.string.feature_downloads_downloading)
                },
                style = MaterialTheme.typography.bodySmall,
                color = muted,
            )
            Spacer(Modifier.height(4.dp))
            if (progress != null) {
                LinearProgressIndicator(progress = { progress }, color = BrandRed, modifier = Modifier.fillMaxWidth().padding(end = 8.dp))
            } else {
                LinearProgressIndicator(color = BrandRed, modifier = Modifier.fillMaxWidth().padding(end = 8.dp))
            }
        }
    }
}

internal fun formatSize(bytes: Long): String = when {
    bytes >= 1_000_000_000 -> String.format(Locale.ROOT, "%.1f GB", bytes / 1e9)
    bytes >= 1_000_000 -> String.format(Locale.ROOT, "%.0f MB", bytes / 1e6)
    else -> String.format(Locale.ROOT, "%.0f KB", bytes / 1e3)
}
