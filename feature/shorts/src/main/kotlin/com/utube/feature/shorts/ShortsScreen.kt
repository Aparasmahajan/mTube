package com.utube.feature.shorts

import android.graphics.Color as AndroidColor
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.utube.core.extractor.model.VideoSummary
import com.utube.core.ui.component.Avatar
import com.utube.core.ui.component.bestUrl
import com.utube.core.ui.format.userMessage
import kotlinx.coroutines.flow.distinctUntilChanged

/** Shorts, as on YouTube: full screen, one per page, swipe up for the next. */
@Composable
internal fun ShortsScreen(
    onChannelClick: (String) -> Unit,
    viewModel: ShortsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.onScreenStopped() }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        when (val current = state) {
            ShortsUiState.Loading -> CircularProgressIndicator(color = Color.White, modifier = Modifier.align(Alignment.Center))
            ShortsUiState.Empty -> Message(stringResource(R.string.feature_shorts_empty), stringResource(R.string.feature_shorts_refresh)) {
                viewModel.load(refresh = true)
            }
            is ShortsUiState.Error -> Message(current.error.userMessage(LocalContext.current), stringResource(R.string.feature_shorts_retry)) {
                viewModel.load(refresh = true)
            }
            is ShortsUiState.Ready -> ShortsPager(current.shorts, viewModel, onChannelClick)
        }
    }
}

@Composable
private fun ShortsPager(shorts: List<VideoSummary>, viewModel: ShortsViewModel, onChannelClick: (String) -> Unit) {
    val pagerState = rememberPagerState { shorts.size }
    LaunchedEffect(pagerState, shorts) {
        snapshotFlow { pagerState.settledPage }.distinctUntilChanged().collect(viewModel::onShortShown)
    }
    // Back from another tab or app: the Short on screen plays again.
    LifecycleEventEffect(Lifecycle.Event.ON_START) { viewModel.onShortShown(pagerState.settledPage) }

    Box(Modifier.fillMaxSize()) {
        VerticalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            key = { shorts[it].id },
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            ShortPage(
                short = shorts[page],
                player = viewModel.player.takeIf { page == pagerState.settledPage },
                onTap = viewModel::togglePause,
                onChannelClick = onChannelClick,
            )
        }
        IconButton(
            onClick = { viewModel.load(refresh = true) },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(8.dp),
        ) {
            Icon(Icons.Outlined.Refresh, stringResource(R.string.feature_shorts_refresh), tint = Color.White)
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun ShortPage(
    short: VideoSummary,
    player: Player?,
    onTap: () -> Unit,
    onChannelClick: (String) -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures(onTap = { onTap() }) },
    ) {
        // The thumbnail shows until the video's first frame (and on the pages either side).
        AsyncImage(
            model = short.thumbnails.bestUrl(minWidth = 720),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        if (player != null) {
            val playing = rememberIsPlaying(player)
            AndroidView(
                factory = { context ->
                    PlayerView(context).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        setShutterBackgroundColor(AndroidColor.TRANSPARENT)
                        setKeepContentOnPlayerReset(false)
                    }
                },
                update = { view ->
                    if (view.player !== player) view.player = player
                    view.keepScreenOn = playing
                },
                onRelease = { view -> view.player = null },
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Title and channel over a fade, bottom left, as on YouTube.
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f))))
                .padding(start = 16.dp, end = 72.dp, top = 48.dp, bottom = 20.dp),
        ) {
            val channelId = short.channelId
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = if (channelId != null) Modifier.clickable { onChannelClick(channelId) } else Modifier,
            ) {
                Avatar(short.channelAvatars, Modifier.size(32.dp), name = short.channelName)
                Spacer(Modifier.width(8.dp))
                Text(
                    short.channelName.orEmpty(),
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                short.title,
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (player != null) PausedBadge(player, Modifier.align(Alignment.Center))
    }
}

/** Whether [player] is playing now, kept current by a listener. */
@Composable
private fun rememberIsPlaying(player: Player): Boolean {
    var playing by remember(player) { mutableStateOf(player.isPlaying) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    return playing
}

/** A play symbol while the Short is paused (after a tap). */
@Composable
private fun PausedBadge(player: Player, modifier: Modifier) {
    var paused by remember(player) { mutableStateOf(!player.playWhenReady) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                paused = !playWhenReady
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    if (paused) {
        Icon(
            Icons.Filled.PlayArrow,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.8f),
            modifier = modifier
                .size(72.dp)
                .background(Color.Black.copy(alpha = 0.35f), CircleShape)
                .padding(12.dp),
        )
    }
}

@Composable
private fun Message(text: String, action: String, onAction: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
    ) {
        Text(text, color = Color.White, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        Button(onClick = onAction, modifier = Modifier.padding(top = 16.dp)) { Text(action) }
    }
}
