package com.utube.feature.musicplayer

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.LibraryAdd
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.RepeatOne
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utube.core.download.Download
import com.utube.core.download.DownloadState
import com.utube.core.player.music.MusicPlayerState
import com.utube.core.player.music.MusicSleepTimer
import com.utube.core.player.music.MusicTrack
import com.utube.core.player.music.RepeatMode
import com.utube.core.ui.component.shareSong
import com.utube.core.ui.format.formatDuration

/** What can open over the player. */
internal enum class PlayerPanel { UP_NEXT, LYRICS, RELATED, SLEEP_TIMER, SPEED, EQUALIZER }

/** The open player around its cover, which [MusicPlayerSheet] draws at [place]. */
@Composable
internal fun NowPlaying(
    state: MusicPlayerState,
    track: MusicTrack,
    place: CoverPlace,
    viewModel: MusicPlayerViewModel,
    onClose: () -> Unit,
    onArtistClick: (String) -> Unit,
    onAlbumClick: (String) -> Unit,
    onPanel: (PlayerPanel) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(start = if (place.isBeside) place.left + place.size else 0.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(PLAYER_HEADER_HEIGHT)
                .padding(horizontal = 12.dp),
        ) {
            IconButton(onClick = onClose, modifier = Modifier.align(Alignment.CenterStart)) {
                Icon(Icons.Outlined.KeyboardArrowDown, stringResource(R.string.feature_music_player_close))
            }
            SongOrVideo(state.videoMode, viewModel::setVideoMode, Modifier.align(Alignment.Center))
            track.albumId?.let { id ->
                IconButton(onClick = { onAlbumClick(id) }, modifier = Modifier.align(Alignment.CenterEnd)) {
                    Icon(Icons.Outlined.Album, stringResource(com.utube.core.ui.R.string.core_ui_go_to_album))
                }
            }
        }
        if (!place.isBeside) Spacer(Modifier.height(place.size))
        Column(
            verticalArrangement = Arrangement.SpaceEvenly,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            TitleRow(track, viewModel, onArtistClick)
            Actions(state, track, viewModel, onPanel)
            SeekBar(state, viewModel)
            Transport(state, viewModel)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                PanelButton(R.string.feature_music_player_up_next) { onPanel(PlayerPanel.UP_NEXT) }
                PanelButton(R.string.feature_music_player_lyrics) { onPanel(PlayerPanel.LYRICS) }
                PanelButton(R.string.feature_music_player_related) { onPanel(PlayerPanel.RELATED) }
            }
        }
    }
}

/** YouTube Music's switch between the song and its music video. */
@Composable
private fun SongOrVideo(isVideo: Boolean, onSelect: (Boolean) -> Unit, modifier: Modifier) {
    Row(
        modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
            .padding(3.dp)
            .selectableGroup(),
    ) {
        listOf(false to R.string.feature_music_player_song, true to R.string.feature_music_player_video).forEach { (video, label) ->
            val selected = video == isVideo
            Text(
                stringResource(label),
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = if (selected) 0.15f else 0f))
                    .selectable(selected, role = Role.RadioButton) { if (!selected) onSelect(video) }
                    .padding(horizontal = 18.dp, vertical = 7.dp),
            )
        }
    }
}

@Composable
private fun TitleRow(track: MusicTrack, viewModel: MusicPlayerViewModel, onArtistClick: (String) -> Unit) {
    val liked by viewModel.isCurrentLiked.collectAsStateWithLifecycle()
    val disliked by viewModel.isCurrentDisliked.collectAsStateWithLifecycle()
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 24.dp, end = 12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier.basicMarquee(),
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
        IconButton(onClick = viewModel::toggleCurrentDislike) {
            Icon(
                if (disliked) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown,
                stringResource(if (disliked) R.string.feature_music_player_undislike else R.string.feature_music_player_dislike),
            )
        }
        IconButton(onClick = viewModel::toggleCurrentLike) {
            Icon(
                if (liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                stringResource(if (liked) com.utube.core.ui.R.string.core_ui_unlike_song else com.utube.core.ui.R.string.core_ui_like_song),
            )
        }
    }
}

@Composable
private fun Actions(state: MusicPlayerState, track: MusicTrack, viewModel: MusicPlayerViewModel, onPanel: (PlayerPanel) -> Unit) {
    val download by viewModel.currentDownload.collectAsStateWithLifecycle()
    var confirmRemove by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 24.dp),
    ) {
        ActionPill(stringResource(R.string.feature_music_player_save), onClick = viewModel::saveCurrentToPlaylist) {
            Icon(Icons.Outlined.LibraryAdd, contentDescription = null, Modifier.size(18.dp))
        }
        ActionPill(stringResource(R.string.feature_music_player_equalizer), onClick = { onPanel(PlayerPanel.EQUALIZER) }) {
            Icon(Icons.Outlined.GraphicEq, contentDescription = null, Modifier.size(18.dp))
        }
        DownloadPill(download, onDownload = viewModel::downloadCurrent, onRemove = { confirmRemove = true })
        ActionPill(stringResource(R.string.feature_music_player_radio), onClick = viewModel::startCurrentRadio) {
            Icon(Icons.Outlined.Sensors, contentDescription = null, Modifier.size(18.dp))
        }
        ActionPill(sleepLabel(state.sleepTimer, viewModel), onClick = { onPanel(PlayerPanel.SLEEP_TIMER) }) {
            Icon(Icons.Outlined.Bedtime, contentDescription = null, Modifier.size(18.dp))
        }
        ActionPill(if (state.speed == 1f) stringResource(R.string.feature_music_player_speed) else speedLabel(state.speed), onClick = { onPanel(PlayerPanel.SPEED) }) {
            Icon(Icons.Outlined.Speed, contentDescription = null, Modifier.size(18.dp))
        }
        ActionPill(stringResource(com.utube.core.ui.R.string.core_ui_share), onClick = { context.shareSong(track.videoId, track.title) }) {
            Icon(Icons.Outlined.Share, contentDescription = null, Modifier.size(18.dp))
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
}

/** "Sleep timer", or how long it still runs. */
@Composable
internal fun sleepLabel(timer: MusicSleepTimer?, viewModel: MusicPlayerViewModel): String = when (timer) {
    null -> stringResource(R.string.feature_music_player_sleep)
    MusicSleepTimer.EndOfSong -> stringResource(R.string.feature_music_player_sleep_end_of_song)
    is MusicSleepTimer.At -> {
        // The clock ticks with the position, a few times a second.
        val progress by viewModel.progress.collectAsStateWithLifecycle()
        remember(progress, timer) { formatDuration(((timer.endsAtMs - SystemClock.elapsedRealtime()) / 1000).coerceAtLeast(0)) }
    }
}

@Composable
private fun ActionPill(label: String, onClick: () -> Unit, icon: @Composable () -> Unit) {
    Surface(onClick = onClick, shape = CircleShape, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
        ) {
            icon()
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Not saved: downloads. On its way: progress, tap to cancel. Saved: tap to remove. Failed: tries again. */
@Composable
private fun DownloadPill(download: Download?, onDownload: () -> Unit, onRemove: () -> Unit) {
    when (download?.state) {
        null, DownloadState.FAILED -> ActionPill(stringResource(R.string.feature_music_player_download), onDownload) {
            Icon(Icons.Outlined.Download, contentDescription = null, Modifier.size(18.dp))
        }
        DownloadState.QUEUED, DownloadState.RUNNING -> ActionPill(stringResource(R.string.feature_music_player_download_running), onRemove) {
            val fraction = download?.progress?.takeIf { download.state == DownloadState.RUNNING }
            if (fraction == null) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                CircularProgressIndicator(progress = { fraction }, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            }
        }
        DownloadState.DONE -> ActionPill(stringResource(R.string.feature_music_player_downloaded), onRemove) {
            Icon(Icons.Filled.DownloadDone, contentDescription = null, Modifier.size(18.dp))
        }
    }
}

@Composable
private fun SeekBar(state: MusicPlayerState, viewModel: MusicPlayerViewModel) {
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    var dragging by remember { mutableStateOf<Float?>(null) }
    val shownMs = dragging?.let { (it * progress.durationMs).toLong() } ?: progress.positionMs
    Column(Modifier.padding(horizontal = 24.dp)) {
        Slider(
            value = dragging ?: progress.fraction,
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                dragging?.let { viewModel.seekTo((it * progress.durationMs).toLong()) }
                dragging = null
            },
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.onSurface,
                activeTrackColor = MaterialTheme.colorScheme.onSurface,
                inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f),
            ),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            SmallText(formatDuration(shownMs / 1000))
            state.audio?.let { audio ->
                val quality = audio.kbps?.let { stringResource(R.string.feature_music_player_audio, audio.codec, it) } ?: audio.codec
                val page = audio.page
                if (page == null) {
                    SmallText(quality)
                } else {
                    // Whoever shares the music for free is named, with a way to its page.
                    val browser = LocalUriHandler.current
                    Box(Modifier.clickable { runCatching { browser.openUri(page) } }) { SmallText("$quality · ${audio.source}") }
                }
            }
            SmallText(if (progress.durationMs > 0) formatDuration(progress.durationMs / 1000) else "")
        }
    }
}

@Composable
private fun SmallText(text: String) =
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Transport(state: MusicPlayerState, viewModel: MusicPlayerViewModel) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
    ) {
        ModeButton(Icons.Outlined.Shuffle, R.string.feature_music_player_shuffle, state.shuffle, viewModel::toggleShuffle)
        IconButton(onClick = viewModel::previous, modifier = Modifier.size(56.dp)) {
            Icon(Icons.Filled.SkipPrevious, stringResource(R.string.feature_music_player_previous), Modifier.size(36.dp))
        }
        Surface(
            onClick = viewModel::togglePlayPause,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.onSurface,
            contentColor = MaterialTheme.colorScheme.surface,
            modifier = Modifier.size(68.dp),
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
        ModeButton(
            if (state.repeat == RepeatMode.ONE) Icons.Outlined.RepeatOne else Icons.Outlined.Repeat,
            R.string.feature_music_player_repeat,
            state.repeat != RepeatMode.OFF,
            viewModel::cycleRepeat,
        )
    }
}

@Composable
private fun ModeButton(icon: ImageVector, label: Int, isOn: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(icon, stringResource(label), tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (isOn) 1f else 0.45f))
    }
}

@Composable
private fun PanelButton(label: Int, onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Text(stringResource(label).uppercase(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}
