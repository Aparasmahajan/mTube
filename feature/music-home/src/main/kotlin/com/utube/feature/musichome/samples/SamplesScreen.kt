package com.utube.feature.musichome.samples

import android.view.LayoutInflater
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.LibraryAdd
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.utube.core.extractor.music.MusicItem
import com.utube.core.extractor.music.artistsText
import com.utube.core.extractor.music.artworkUrl
import com.utube.core.ui.component.LightStatusBarIcons
import com.utube.core.ui.component.shareVideo
import com.utube.core.ui.format.userMessage
import com.utube.core.ui.music.LocalLikedSongs
import com.utube.core.ui.music.LocalMusicNavigator
import com.utube.core.ui.music.LocalSongActions
import com.utube.feature.musichome.R
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull

/** The Samples tab: a moment of one music video per page, swipe up for the next. */
@Composable
internal fun SamplesScreen(modifier: Modifier = Modifier, viewModel: SamplesViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleStartEffect(viewModel) {
        viewModel.onScreenStarted()
        onStopOrDispose { viewModel.onScreenStopped() }
    }
    LightStatusBarIcons()

    Box(modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        val samples = state.samples
        when {
            samples.isNotEmpty() -> SamplesPager(state, viewModel)
            state.isLoading -> CircularProgressIndicator(color = Color.White)
            else -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
                Text(
                    state.error?.userMessage(LocalContext.current) ?: stringResource(R.string.feature_music_samples_empty),
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
                Button(onClick = viewModel::load, modifier = Modifier.padding(top = 16.dp)) {
                    Text(stringResource(com.utube.core.ui.R.string.core_ui_retry))
                }
            }
        }
    }
}

@Composable
private fun SamplesPager(state: SamplesUiState, viewModel: SamplesViewModel) {
    val samples by rememberUpdatedState(state.samples)
    val pagerState = rememberPagerState { samples.size }
    LaunchedEffect(pagerState) {
        // The page in view changes halfway through a swipe, so the next sample starts right then.
        snapshotFlow { samples.getOrNull(pagerState.currentPage)?.videoId }
            .filterNotNull()
            .distinctUntilChanged()
            .collect(viewModel::onShown)
    }
    VerticalPager(
        state = pagerState,
        beyondViewportPageCount = 1,
        key = { samples[it].videoId },
        flingBehavior = PagerDefaults.flingBehavior(pagerState, snapPositionalThreshold = 0.25f),
        modifier = Modifier.fillMaxSize(),
    ) { page ->
        val song = samples[page]
        Sample(
            song = song,
            player = state.players[song.videoId],
            isCurrent = page == pagerState.currentPage,
            isFailed = song.videoId in state.failed,
            onPlaySong = { viewModel.playSong(song) },
        )
    }
}

@Composable
private fun Sample(song: MusicItem.Song, player: Player?, isCurrent: Boolean, isFailed: Boolean, onPlaySong: () -> Unit) {
    var isPlaying by remember(player) { mutableStateOf(player?.isPlaying == true) }
    var isPaused by remember(player) { mutableStateOf(player?.playWhenReady == false) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                isPlaying = player.isPlaying
                isPaused = !player.playWhenReady
            }
        }
        player?.addListener(listener)
        onDispose { player?.removeListener(listener) }
    }
    Box(
        Modifier
            .fillMaxSize()
            .clickable(interactionSource = null, indication = null) { player?.run { if (playWhenReady) pause() else play() } },
    ) {
        // Music videos are wide: their picture, out of focus, fills the rest of the screen.
        AsyncImage(
            model = song.thumbnails.artworkUrl(544),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alpha = 0.45f,
            modifier = Modifier.fillMaxSize().blur(32.dp),
        )
        if (player != null) {
            AndroidView(
                factory = { context -> LayoutInflater.from(context).inflate(R.layout.feature_music_sample_player, null) as PlayerView },
                update = { view ->
                    if (view.player !== player) view.player = player
                    view.keepScreenOn = isPlaying
                },
                onRelease = { view -> view.player = null },
                modifier = Modifier.fillMaxSize(),
            )
        }
        when {
            isFailed -> Text(stringResource(R.string.feature_music_samples_failed), color = Color.White, modifier = Modifier.align(Alignment.Center))
            isCurrent && player == null -> CircularProgressIndicator(color = Color.White, modifier = Modifier.align(Alignment.Center))
            isCurrent && isPaused -> Icon(
                Icons.Filled.PlayArrow,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(72.dp)
                    .background(Color.Black.copy(alpha = 0.4f), CircleShape)
                    .padding(12.dp),
            )
        }
        About(song, onPlaySong, Modifier.align(Alignment.BottomStart))
    }
}

@Composable
private fun About(song: MusicItem.Song, onPlaySong: () -> Unit, modifier: Modifier) {
    val actions = LocalSongActions.current
    val navigator = LocalMusicNavigator.current
    val context = LocalContext.current
    val liked = song.videoId in LocalLikedSongs.current
    val artistId = song.artists.firstNotNullOfOrNull { it.id }
    Column(
        modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f))))
            .padding(start = 16.dp, end = 16.dp, top = 48.dp, bottom = 20.dp),
    ) {
        Text(song.title, color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            song.artistsText,
            color = Color.White.copy(alpha = 0.8f),
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = if (artistId != null && navigator != null) Modifier.clickable { navigator.openArtist(artistId) } else Modifier,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(top = 12.dp),
        ) {
            Button(
                onClick = onPlaySong,
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                modifier = Modifier.padding(end = 8.dp),
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, Modifier.size(20.dp))
                Text(stringResource(R.string.feature_music_samples_play), Modifier.padding(start = 6.dp))
            }
            if (actions != null) {
                Action(
                    if (liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                    stringResource(if (liked) com.utube.core.ui.R.string.core_ui_unlike_song else com.utube.core.ui.R.string.core_ui_like_song),
                ) { actions.toggleLike(song) }
                Action(Icons.Outlined.LibraryAdd, stringResource(R.string.feature_music_samples_save)) { actions.saveToPlaylist(song) }
            }
            Action(Icons.Outlined.Share, stringResource(R.string.feature_music_samples_share)) { context.shareVideo(song.videoId, song.title) }
        }
    }
}

@Composable
private fun Action(icon: ImageVector, label: String, onClick: () -> Unit) {
    Icon(
        icon,
        contentDescription = label,
        tint = Color.White,
        modifier = Modifier
            .clickable(role = Role.Button, onClick = onClick)
            .padding(12.dp)
            .size(24.dp),
    )
}
