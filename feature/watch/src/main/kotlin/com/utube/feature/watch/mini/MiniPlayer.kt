package com.utube.feature.watch.mini

import android.graphics.Color as AndroidColor
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.utube.core.player.NowPlaying
import com.utube.core.ui.gesture.swipeGestures
import com.utube.core.ui.pip.PipHost
import com.utube.core.ui.pip.findActivity
import com.utube.core.ui.pip.pipAspectRatio
import com.utube.core.ui.theme.BrandRed
import com.utube.feature.watch.R
import com.utube.feature.watch.player.rememberPlayerUiState

/**
 * The collapsed player shown above the bottom bar while a video plays and its watch page isn't
 * on screen. Tapping it reopens the watch page; the close button ends playback.
 */
@Composable
fun MiniPlayer(
    onOpen: (videoId: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MiniPlayerViewModel = hiltViewModel(),
) {
    val nowPlaying by viewModel.nowPlaying.collectAsStateWithLifecycle()
    val current = nowPlaying ?: return
    MiniPlayerContent(current, viewModel.player, onOpen = { onOpen(current.videoId) }, onClose = viewModel::close, modifier = modifier)
}

/**
 * Picture-in-picture for the mini player's video: while it plays, leaving the app shrinks it
 * into a PiP window (as the watch page does), and in PiP this draws it over the whole window.
 * Keep it composed wherever the mini player can show; hide [MiniPlayer] itself while [inPip],
 * since a player renders to one surface at a time.
 */
@OptIn(UnstableApi::class)
@Composable
fun MiniPlayerPip(
    inPip: Boolean,
    modifier: Modifier = Modifier,
    viewModel: MiniPlayerViewModel = hiltViewModel(),
) {
    val nowPlaying by viewModel.nowPlaying.collectAsStateWithLifecycle()
    val player = viewModel.player
    val state = rememberPlayerUiState(player)
    val pipHost = LocalContext.current.findActivity() as? PipHost
    val eligible = nowPlaying != null && state.wantsToPlay
    DisposableEffect(pipHost, eligible, state.videoWidth, state.videoHeight) {
        pipHost?.setPipEligible(viewModel, eligible, pipAspectRatio(state.videoWidth, state.videoHeight))
        onDispose { pipHost?.setPipEligible(viewModel, false, null) }
    }
    if (!inPip || nowPlaying == null) return
    AndroidView(
        factory = { context ->
            PlayerView(context).apply {
                useController = false
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setShutterBackgroundColor(AndroidColor.BLACK)
                setKeepContentOnPlayerReset(true)
            }
        },
        update = { view ->
                    if (view.player !== player) view.player = player
                    view.keepScreenOn = state.isPlaying
                },
        onRelease = { view -> view.player = null },
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
    )
}

@OptIn(UnstableApi::class)
@Composable
private fun MiniPlayerContent(
    nowPlaying: NowPlaying,
    player: Player,
    onOpen: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state = rememberPlayerUiState(player)
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        // As on YouTube: swipe up opens the video, sideways dismisses it.
        modifier = modifier
            .fillMaxWidth()
            .swipeGestures(follow = true, onSwipeUp = onOpen, onSwipeLeft = onClose, onSwipeRight = onClose),
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(MINI_HEIGHT)
                    .clickable(onClick = onOpen),
            ) {
                AndroidView(
                    factory = { context ->
                        PlayerView(context).apply {
                            useController = false
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            setShutterBackgroundColor(AndroidColor.BLACK)
                            setKeepContentOnPlayerReset(true)
                        }
                    },
                    update = { view ->
                    if (view.player !== player) view.player = player
                    view.keepScreenOn = state.isPlaying
                },
                    onRelease = { view -> view.player = null },
                    modifier = Modifier
                        .fillMaxHeight()
                        .aspectRatio(16f / 9f)
                        .background(Color.Black),
                )
                Column(
                    Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp),
                ) {
                    Text(
                        nowPlaying.title,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        nowPlaying.channelName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { if (player.isPlaying) player.pause() else player.play() }) {
                    Icon(
                        if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        stringResource(if (state.isPlaying) R.string.feature_watch_pause else R.string.feature_watch_play),
                    )
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, stringResource(R.string.feature_watch_close_player))
                }
                Spacer(Modifier.width(4.dp))
            }
            // Progress along the bottom edge, as on YouTube.
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .drawBehind {
                        val fraction = if (state.durationMs > 0) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
                        drawRect(Color.Gray.copy(alpha = 0.3f))
                        drawRect(BrandRed, size = size.copy(width = size.width * fraction))
                    },
            )
        }
    }
}

private val MINI_HEIGHT = 64.dp
