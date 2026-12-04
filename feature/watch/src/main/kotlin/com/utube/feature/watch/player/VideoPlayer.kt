package com.utube.feature.watch.player

import android.graphics.Color as AndroidColor
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.Forward5
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Replay30
import androidx.compose.material.icons.filled.Replay5
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.utube.core.player.SkipRange
import com.utube.core.ui.format.formatDuration
import com.utube.core.ui.theme.BrandRed
import com.utube.feature.watch.R
import kotlinx.coroutines.delay

private const val DEFAULT_SEEK_STEP_SECONDS = 10
private const val AUTO_HIDE_MS = 3_000L

/**
 * Video surface with phone-style controls: tap to show/hide, double-tap a side to skip 10 s,
 * a red seek bar, and a thin progress line while the controls are hidden.
 */
@OptIn(UnstableApi::class)
@Composable
internal fun VideoPlayer(
    player: Player,
    title: String?,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onBack: () -> Unit,
    onSettings: (() -> Unit)?,
    modifier: Modifier = Modifier,
    state: PlayerUiState = rememberPlayerUiState(player),
    skipRanges: List<SkipRange> = emptyList(),
    /** False in picture-in-picture: just the video. */
    showControls: Boolean = true,
    /** How far a double-tap and the ± buttons seek. */
    seekStepSeconds: Int = DEFAULT_SEEK_STEP_SECONDS,
) {
    val seekStepMs = seekStepSeconds * 1_000L
    var controlsVisible by remember { mutableStateOf(true) }
    var interactions by remember { mutableIntStateOf(0) }
    var scrubMs by remember { mutableStateOf<Long?>(null) }
    var skip by remember { mutableStateOf<Skip?>(null) }
    // Pinch to zoom, fullscreen only (as on YouTube): fill the screen, cropping, or fit it whole.
    var zoomToFill by remember { mutableStateOf(false) }
    var zoomLabel by remember { mutableStateOf<Int?>(null) }
    KeepScreenOnWhilePlaying(player)

    // Hide the controls a few seconds after the last interaction, while playing.
    LaunchedEffect(controlsVisible, state.isPlaying, interactions, scrubMs) {
        if (controlsVisible && state.isPlaying && scrubMs == null) {
            delay(AUTO_HIDE_MS)
            controlsVisible = false
        }
    }
    LaunchedEffect(zoomLabel) {
        if (zoomLabel != null) {
            delay(1_200)
            zoomLabel = null
        }
    }
    LaunchedEffect(skip) {
        if (skip != null) {
            delay(700)
            skip = null
        }
    }

    fun seekBy(deltaMs: Long) {
        val target = (player.currentPosition + deltaMs).coerceIn(0, state.durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE)
        player.seekTo(target)
        interactions++
    }

    Box(
        modifier
            .background(Color.Black)
            .pointerInput(player, showControls, seekStepSeconds) {
                if (!showControls) return@pointerInput
                detectTapGestures(
                    onTap = {
                        controlsVisible = !controlsVisible
                        interactions++
                    },
                    onDoubleTap = { offset ->
                        val forward = offset.x > size.width / 2
                        seekBy(if (forward) seekStepMs else -seekStepMs)
                        skip = Skip(forward, (skip?.takeIf { it.forward == forward }?.seconds ?: 0) + seekStepSeconds)
                    },
                )
            }
            .pinchToZoom(enabled = showControls && isFullscreen) { zoomIn ->
                if (zoomIn != zoomToFill) {
                    zoomToFill = zoomIn
                    zoomLabel = if (zoomIn) R.string.feature_watch_zoom_fill else R.string.feature_watch_zoom_fit
                }
            },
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
                view.resizeMode = if (isFullscreen && zoomToFill) {
                    AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                } else {
                    AspectRatioFrameLayout.RESIZE_MODE_FIT
                }
            },
            onRelease = { view -> view.player = null },
            modifier = Modifier.fillMaxSize(),
        )

        zoomLabel?.let { label ->
            Text(
                stringResource(label),
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 24.dp)
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }

        skip?.let { SkipIndicator(it, Modifier.align(if (it.forward) Alignment.CenterEnd else Alignment.CenterStart)) }

        AnimatedVisibility(visible = showControls && controlsVisible, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
            Controls(
                state = state,
                player = player,
                title = title,
                skipRanges = skipRanges,
                scrubMs = scrubMs,
                isFullscreen = isFullscreen,
                onBack = if (isFullscreen) onToggleFullscreen else onBack,
                onSettings = onSettings,
                onToggleFullscreen = onToggleFullscreen,
                seekStepMs = seekStepMs,
                onSeekBy = ::seekBy,
                onScrub = { scrubMs = it },
                onSeek = {
                    player.seekTo(it)
                    interactions++
                },
                onInteraction = { interactions++ },
            )
        }

        if (state.isBuffering && !controlsVisible) {
            CircularProgressIndicator(color = Color.White, modifier = Modifier.align(Alignment.Center))
        }

        if (showControls && !controlsVisible && !state.isLive && state.durationMs > 0) {
            // Thin progress line along the bottom edge while the controls are hidden.
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(2.dp)
                    .drawBehind {
                        val fraction = (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f)
                        drawRect(Color.White.copy(alpha = 0.3f))
                        drawRect(BrandRed, size = size.copy(width = size.width * fraction))
                    },
            )
        }

        state.error?.takeIf { showControls }?.let { error ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(16.dp),
            ) {
                Text(
                    stringResource(R.string.feature_watch_playback_error, error.errorCodeName),
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                )
                TextButton(onClick = {
                    player.prepare()
                    player.play()
                }) { Text(stringResource(R.string.feature_watch_retry), color = Color.White) }
            }
        }
    }
}

/**
 * Two-finger pinch: [onPinch] with true for out (zoom in) or false for in, once per gesture when
 * the spread passes a threshold. Two-finger moves are consumed so they don't count as swipes;
 * single-finger input is left to the tap and swipe handlers.
 */
private fun Modifier.pinchToZoom(enabled: Boolean, onPinch: (zoomIn: Boolean) -> Unit): Modifier =
    pointerInput(enabled) {
        if (!enabled) return@pointerInput
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            var zoom = 1f
            var done = false
            do {
                val event = awaitPointerEvent()
                if (event.changes.count { it.pressed } >= 2) {
                    zoom *= event.calculateZoom()
                    event.changes.forEach { it.consume() }
                    if (!done && (zoom > PINCH_THRESHOLD || zoom < 1 / PINCH_THRESHOLD)) {
                        onPinch(zoom > 1f)
                        done = true
                    }
                }
            } while (event.changes.any { it.pressed })
        }
    }

private const val PINCH_THRESHOLD = 1.15f

private fun rewindIcon(stepMs: Long): ImageVector = when (stepMs) {
    5_000L -> Icons.Filled.Replay5
    10_000L -> Icons.Filled.Replay10
    30_000L -> Icons.Filled.Replay30
    else -> Icons.Filled.FastRewind
}

private fun forwardIcon(stepMs: Long): ImageVector = when (stepMs) {
    5_000L -> Icons.Filled.Forward5
    10_000L -> Icons.Filled.Forward10
    30_000L -> Icons.Filled.Forward30
    else -> Icons.Filled.FastForward
}

@Composable
private fun Controls(
    state: PlayerUiState,
    player: Player,
    title: String?,
    skipRanges: List<SkipRange>,
    scrubMs: Long?,
    isFullscreen: Boolean,
    onBack: () -> Unit,
    onSettings: (() -> Unit)?,
    onToggleFullscreen: () -> Unit,
    seekStepMs: Long,
    onSeekBy: (Long) -> Unit,
    onScrub: (Long?) -> Unit,
    onSeek: (Long) -> Unit,
    onInteraction: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f)),
    ) {
        // Top: minimize/back, title in fullscreen, settings.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(4.dp),
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    if (isFullscreen) Icons.AutoMirrored.Filled.ArrowBack else Icons.Filled.KeyboardArrowDown,
                    stringResource(R.string.feature_watch_back),
                    tint = Color.White,
                )
            }
            Text(
                text = if (isFullscreen) title.orEmpty() else "",
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (onSettings != null) {
                IconButton(onClick = onSettings) {
                    Icon(Icons.Outlined.Settings, stringResource(R.string.feature_watch_player_settings), tint = Color.White)
                }
            }
        }

        // Center: skip back, play/pause (or spinner / replay), skip forward.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(40.dp),
            modifier = Modifier.align(Alignment.Center),
        ) {
            IconButton(onClick = { onSeekBy(-seekStepMs) }, enabled = !state.isLive) {
                Icon(rewindIcon(seekStepMs), stringResource(R.string.feature_watch_rewind), tint = Color.White, modifier = Modifier.size(32.dp))
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(64.dp)
                    .background(Color.Black.copy(alpha = 0.35f), CircleShape),
            ) {
                when {
                    state.isBuffering && !state.isPlaying -> CircularProgressIndicator(color = Color.White, modifier = Modifier.size(40.dp))
                    state.isEnded -> IconButton(onClick = {
                        player.seekTo(0)
                        player.play()
                        onInteraction()
                    }, modifier = Modifier.size(64.dp)) {
                        Icon(Icons.Filled.Replay, stringResource(R.string.feature_watch_replay), tint = Color.White, modifier = Modifier.size(40.dp))
                    }
                    else -> IconButton(onClick = {
                        if (player.isPlaying) player.pause() else player.play()
                        onInteraction()
                    }, modifier = Modifier.size(64.dp)) {
                        Icon(
                            if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            stringResource(if (state.isPlaying) R.string.feature_watch_pause else R.string.feature_watch_play),
                            tint = Color.White,
                            modifier = Modifier.size(44.dp),
                        )
                    }
                }
            }
            IconButton(onClick = { onSeekBy(seekStepMs) }, enabled = !state.isLive) {
                Icon(forwardIcon(seekStepMs), stringResource(R.string.feature_watch_forward), tint = Color.White, modifier = Modifier.size(32.dp))
            }
        }

        // Bottom: time, fullscreen, seek bar.
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.isLive) {
                    Box(Modifier.size(8.dp).background(BrandRed, CircleShape))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.feature_watch_live), color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
                } else if (state.durationMs > 0) {
                    Text(
                        text = formatDuration((scrubMs ?: state.positionMs) / 1000) + " / " + formatDuration(state.durationMs / 1000),
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onToggleFullscreen) {
                    Icon(
                        if (isFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                        stringResource(if (isFullscreen) R.string.feature_watch_exit_fullscreen else R.string.feature_watch_fullscreen),
                        tint = Color.White,
                    )
                }
            }
            if (!state.isLive && state.durationMs > 0) {
                SeekBar(
                    positionMs = state.positionMs,
                    bufferedMs = state.bufferedMs,
                    durationMs = state.durationMs,
                    skipRanges = skipRanges,
                    onScrub = onScrub,
                    onSeek = onSeek,
                    modifier = Modifier.padding(bottom = if (isFullscreen) 16.dp else 0.dp),
                )
            }
        }
    }
}

private data class Skip(val forward: Boolean, val seconds: Int)

/** "10 seconds" bubble on the side that was double-tapped. */
@Composable
private fun SkipIndicator(skip: Skip, modifier: Modifier = Modifier) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxHeight()
            .width(140.dp)
            .background(Color.White.copy(alpha = 0.12f), CircleShape),
    ) {
        Icon(if (skip.forward) Icons.Filled.FastForward else Icons.Filled.FastRewind, contentDescription = null, tint = Color.White)
        Text(
            pluralStringResource(R.plurals.feature_watch_skip_seconds, skip.seconds, skip.seconds),
            color = Color.White,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
private fun KeepScreenOnWhilePlaying(player: Player) {
    val view = LocalView.current
    DisposableEffect(player, view) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                view.keepScreenOn = isPlaying
            }
        }
        player.addListener(listener)
        view.keepScreenOn = player.isPlaying
        onDispose {
            player.removeListener(listener)
            view.keepScreenOn = false
        }
    }
}
