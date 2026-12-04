package com.utube.feature.musicplayer

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.RepeatOne
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.utube.core.download.Download
import com.utube.core.download.DownloadState
import com.utube.core.player.music.MusicTrack
import com.utube.core.player.music.RepeatMode
import com.utube.core.ui.format.formatDuration
import com.utube.core.ui.gesture.swipeGestures
import com.utube.core.ui.music.LocalSongActions

/**
 * Wraps the music app: provides the ⋮ menu's queue actions to every screen and reports queue
 * confirmations and playback problems as toasts.
 */
@Composable
fun MusicActionsHost(content: @Composable () -> Unit, viewModel: MusicPlayerViewModel = hiltViewModel()) {
    val context = LocalContext.current
    LaunchedEffect(viewModel) {
        viewModel.errors.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            val text = when (message) {
                QueueMessage.PLAY_NEXT -> R.string.feature_music_player_added_next
                QueueMessage.ADDED -> R.string.feature_music_player_added_queue
                QueueMessage.RADIO -> R.string.feature_music_player_radio_started
                QueueMessage.DOWNLOADING -> R.string.feature_music_player_downloading
            }
            Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
        }
    }
    CompositionLocalProvider(LocalSongActions provides viewModel, content = content)
}

/** The bar above the bottom navigation while something plays. Tapping it opens the player. */
@Composable
fun MiniMusicPlayer(
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MusicPlayerViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val track = state.current ?: return
    val progress by viewModel.progress.collectAsStateWithLifecycle()

    val hasNext = state.currentIndex < state.queue.lastIndex
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        // As in YouTube Music: swipe up opens the player, sideways changes track.
        modifier = modifier
            .fillMaxWidth()
            .swipeGestures(
                follow = true,
                onSwipeUp = onOpen,
                onSwipeLeft = if (hasNext) viewModel::next else null,
                onSwipeRight = viewModel::previous,
            ),
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clickable(onClick = onOpen)
                    .padding(start = 8.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            ) {
                TrackArtwork(track, Modifier.size(44.dp), RoundedCornerShape(4.dp))
                Column(
                    Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp),
                ) {
                    Text(track.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        track.artists,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                PlayPauseButton(state.isPlaying, state.isBuffering, viewModel::togglePlayPause)
                IconButton(onClick = viewModel::next, enabled = hasNext) {
                    Icon(Icons.Filled.SkipNext, stringResource(R.string.feature_music_player_next))
                }
            }
            LinearProgressIndicator(
                progress = { progress.fraction },
                color = MaterialTheme.colorScheme.onSurface,
                trackColor = Color.Transparent,
                drawStopIndicator = {},
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
            )
        }
    }
}

@Composable
private fun PlayPauseButton(isPlaying: Boolean, isBuffering: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        if (isBuffering && !isPlaying) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        } else if (isPlaying) {
            Icon(Icons.Filled.Pause, stringResource(R.string.feature_music_player_pause))
        } else {
            Icon(Icons.Filled.PlayArrow, stringResource(R.string.feature_music_player_play))
        }
    }
}

@Composable
private fun TrackArtwork(track: MusicTrack, modifier: Modifier, shape: androidx.compose.ui.graphics.Shape) {
    AsyncImage(
        model = track.artworkUrl,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
    )
}

/** Full-screen Now playing: artwork, title, seek bar, transport controls and Up next. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MusicPlayerScreen(
    onClose: () -> Unit,
    onArtistClick: (String) -> Unit,
    onLyricsClick: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MusicPlayerViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val download by viewModel.currentDownload.collectAsStateWithLifecycle()
    var showQueue by rememberSaveable { mutableStateOf(false) }
    var showEqualizer by rememberSaveable { mutableStateOf(false) }
    var confirmRemove by rememberSaveable { mutableStateOf(false) }
    val track = state.current

    LaunchedEffect(track == null) { if (track == null) onClose() }
    if (track == null) return

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            // As in YouTube Music: swipe down closes the player, up shows what's next.
            .swipeGestures(onSwipeDown = onClose, onSwipeUp = { showQueue = true })
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) {
                Icon(Icons.Outlined.KeyboardArrowDown, stringResource(R.string.feature_music_player_close))
            }
            Spacer(Modifier.weight(1f))
            if (state.isRadio) {
                Text(
                    stringResource(R.string.feature_music_player_radio),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.weight(1f))
            DownloadButton(
                download = download,
                onDownload = viewModel::downloadCurrent,
                onRemove = { confirmRemove = true },
            )
            IconButton(onClick = { showEqualizer = true }) {
                Icon(Icons.Outlined.GraphicEq, stringResource(R.string.feature_music_player_equalizer))
            }
            IconButton(onClick = { showQueue = true }) {
                Icon(Icons.AutoMirrored.Outlined.QueueMusic, stringResource(R.string.feature_music_player_up_next))
            }
        }

        Spacer(Modifier.weight(0.5f))
        TrackArtwork(
            track,
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                // Swipe the cover sideways to change track.
                .swipeGestures(
                    follow = true,
                    onSwipeLeft = if (state.currentIndex < state.queue.lastIndex) viewModel::next else null,
                    onSwipeRight = viewModel::previous,
                ),
            RoundedCornerShape(8.dp),
        )
        Spacer(Modifier.weight(0.5f))

        Column(Modifier.fillMaxWidth()) {
            Text(
                track.title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                track.artists,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = track.artistId?.let { id -> Modifier.clickable { onArtistClick(id) } } ?: Modifier,
            )
        }

        SeekBar(progress, onSeek = viewModel::seekTo)

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            IconButton(onClick = viewModel::toggleShuffle) {
                Icon(
                    Icons.Outlined.Shuffle,
                    stringResource(R.string.feature_music_player_shuffle),
                    tint = if (state.shuffle) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                )
            }
            IconButton(onClick = viewModel::previous, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Filled.SkipPrevious, stringResource(R.string.feature_music_player_previous), Modifier.size(36.dp))
            }
            Surface(
                onClick = viewModel::togglePlayPause,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.onSurface,
                contentColor = MaterialTheme.colorScheme.surface,
                modifier = Modifier.size(72.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    when {
                        state.isBuffering && !state.isPlaying -> CircularProgressIndicator(
                            Modifier.size(32.dp),
                            color = MaterialTheme.colorScheme.surface,
                            strokeWidth = 3.dp,
                        )
                        state.isPlaying -> Icon(Icons.Filled.Pause, stringResource(R.string.feature_music_player_pause), Modifier.size(40.dp))
                        else -> Icon(Icons.Filled.PlayArrow, stringResource(R.string.feature_music_player_play), Modifier.size(40.dp))
                    }
                }
            }
            IconButton(
                onClick = viewModel::next,
                enabled = state.currentIndex < state.queue.lastIndex || state.repeat == RepeatMode.ALL,
                modifier = Modifier.size(56.dp),
            ) {
                Icon(Icons.Filled.SkipNext, stringResource(R.string.feature_music_player_next), Modifier.size(36.dp))
            }
            IconButton(onClick = viewModel::cycleRepeat) {
                Icon(
                    if (state.repeat == RepeatMode.ONE) Icons.Outlined.RepeatOne else Icons.Outlined.Repeat,
                    stringResource(R.string.feature_music_player_repeat),
                    tint = if (state.repeat != RepeatMode.OFF) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
        ) {
            TextButton(onClick = { showQueue = true }) {
                Text(stringResource(R.string.feature_music_player_up_next).uppercase(), style = MaterialTheme.typography.labelLarge)
            }
            TextButton(onClick = onLyricsClick) {
                Text(stringResource(R.string.feature_music_player_lyrics).uppercase(), style = MaterialTheme.typography.labelLarge)
            }
        }
    }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text(stringResource(R.string.feature_music_player_remove_download_title)) },
            text = { Text(stringResource(R.string.feature_music_player_remove_download_text, track.title)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = false
                    viewModel.removeCurrentDownload()
                }) { Text(stringResource(R.string.feature_music_player_remove_download_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemove = false }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }

    if (showEqualizer) EqualizerSheet(onDismiss = { showEqualizer = false })

    if (showQueue) {
        ModalBottomSheet(
            onDismissRequest = { showQueue = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            QueueList(
                queue = state.queue,
                currentIndex = state.currentIndex,
                isLoading = state.isLoadingQueue,
                onSkipTo = viewModel::skipTo,
                onRemove = viewModel::removeAt,
            )
        }
    }
}

/**
 * Not saved: a download arrow. On its way: progress (tap to cancel). Saved: a filled check
 * (tap to remove). Failed: the arrow again, which retries.
 */
@Composable
private fun DownloadButton(download: Download?, onDownload: () -> Unit, onRemove: () -> Unit) {
    when (download?.state) {
        null, DownloadState.FAILED -> IconButton(onClick = onDownload) {
            Icon(Icons.Outlined.Download, stringResource(R.string.feature_music_player_download))
        }
        DownloadState.QUEUED, DownloadState.RUNNING -> IconButton(onClick = onRemove) {
            val fraction = download?.progress
            if (fraction == null || download?.state == DownloadState.QUEUED) {
                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            } else {
                CircularProgressIndicator(progress = { fraction }, modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
            }
        }
        DownloadState.DONE -> IconButton(onClick = onRemove) {
            Icon(Icons.Filled.DownloadDone, stringResource(R.string.feature_music_player_downloaded))
        }
    }
}

@Composable
private fun SeekBar(progress: Progress, onSeek: (Long) -> Unit) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val fraction = dragging ?: progress.fraction
    Column(Modifier.padding(vertical = 8.dp)) {
        Slider(
            value = fraction,
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                dragging?.let { onSeek((it * progress.durationMs).toLong()) }
                dragging = null
            },
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.onSurface,
                activeTrackColor = MaterialTheme.colorScheme.onSurface,
                inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f),
            ),
        )
        Row(Modifier.fillMaxWidth()) {
            val shownMs = dragging?.let { (it * progress.durationMs).toLong() } ?: progress.positionMs
            Text(formatDuration(shownMs / 1000), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            if (progress.durationMs > 0) {
                Text(
                    formatDuration(progress.durationMs / 1000),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun QueueList(
    queue: List<MusicTrack>,
    currentIndex: Int,
    isLoading: Boolean,
    onSkipTo: (Int) -> Unit,
    onRemove: (Int) -> Unit,
) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = currentIndex.coerceAtLeast(0))
    Text(
        stringResource(R.string.feature_music_player_up_next),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
    HorizontalDivider()
    LazyColumn(state = listState, modifier = Modifier.fillMaxWidth()) {
        itemsIndexed(queue) { index, track ->
            val isCurrent = index == currentIndex
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (isCurrent) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                    .clickable { onSkipTo(index) }
                    .padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            ) {
                TrackArtwork(track, Modifier.size(48.dp), RoundedCornerShape(4.dp))
                Column(
                    Modifier
                        .weight(1f)
                        .padding(horizontal = 16.dp),
                ) {
                    Text(
                        track.title,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (isCurrent) FontWeight.Bold else null,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        listOfNotNull(track.artists, track.durationSeconds?.let { formatDuration(it.toLong()) }).joinToString(" • "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!isCurrent) {
                    IconButton(onClick = { onRemove(index) }) {
                        Icon(Icons.Outlined.Close, stringResource(R.string.feature_music_player_remove))
                    }
                } else {
                    Spacer(Modifier.width(48.dp))
                }
            }
        }
        if (isLoading) {
            item {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator(Modifier.size(28.dp)) }
            }
        }
    }
}
