package com.utube.feature.watch.player

import android.view.LayoutInflater
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.ClosedCaptionOff
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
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
import com.utube.core.extractor.model.CaptionCue
import com.utube.core.extractor.model.Chapter
import com.utube.core.extractor.model.Storyboard
import com.utube.core.player.SkipRange
import com.utube.core.ui.format.formatDuration
import com.utube.core.ui.format.speedLabel
import com.utube.core.ui.theme.BrandRed
import com.utube.feature.watch.R
import com.utube.feature.watch.sheet.PlayerSheetViewModel
import kotlinx.coroutines.delay

private const val DEFAULT_SEEK_STEP_SECONDS = 10
private const val AUTO_HIDE_MS = 3_000L

/** The video itself. One instance follows the player from the open page to the floating window. */
@OptIn(UnstableApi::class)
@Composable
internal fun PlayerSurface(
    player: Player,
    state: PlayerUiState,
    zoomToFill: Boolean,
    modifier: Modifier = Modifier,
    /** The view the video is drawn in, once it's there, and null when it's gone. */
    onTexture: (TextureView?) -> Unit = {},
) {
    AndroidView(
        factory = { context ->
            val view = LayoutInflater.from(context).inflate(R.layout.feature_watch_player, null) as PlayerView
            onTexture(view.videoSurfaceView as? TextureView)
            view
        },
        update = { view ->
            if (view.player !== player) view.player = player
            view.keepScreenOn = state.isPlaying
            view.resizeMode = if (zoomToFill) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
        },
        onRelease = { view ->
            onTexture(null)
            view.player = null
        },
        modifier = modifier.fillMaxSize(),
    )
}

/**
 * Phone-style controls over the video: tap to show/hide, double-tap a side to skip 10 s, a red
 * seek bar with previews, captions, and a thin progress line while the controls are hidden.
 */
@Composable
internal fun PlayerOverlay(
    player: Player,
    state: PlayerUiState,
    title: String?,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onBack: () -> Unit,
    onSettings: (() -> Unit)?,
    zoomToFill: Boolean,
    onZoomToFill: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    skipRanges: List<SkipRange> = emptyList(),
    chapters: List<Chapter> = emptyList(),
    storyboard: Storyboard? = null,
    /** Opens the film strip at a position; null when the video has no frames to show in it. */
    onPreciseSeek: ((Long) -> Unit)? = null,
    captions: List<CaptionCue> = emptyList(),
    /** Null when the video has no captions. */
    onCaptions: (() -> Unit)? = null,
    captionsOn: Boolean = false,
    /** False while the player moves, floats or is in picture-in-picture: just the video. */
    showControls: Boolean = true,
    /** Keep the thin progress line in fullscreen too. */
    fullscreenProgressLine: Boolean = false,
    /** False while the player still holds another video, whose times don't apply. */
    isLoaded: Boolean = true,
    /** How far a double-tap seeks. */
    seekStepSeconds: Int = DEFAULT_SEEK_STEP_SECONDS,
    /** The previous video (or back to the start), as on YouTube. */
    onPrevious: (() -> Unit)? = null,
    /** The next video; null when there's none. */
    onNext: (() -> Unit)? = null,
    /** The speed while pressed and held, as on YouTube. */
    holdSpeed: Float = 2f,
    /** Press and hold started (true) or ended (false); null turns it off. */
    onHold: ((Boolean) -> Unit)? = null,
    upNext: PlayerSheetViewModel.UpNext? = null,
    onPlayNext: () -> Unit = {},
    onCancelNext: () -> Unit = {},
) {
    var holding by remember { mutableStateOf(false) }
    val currentOnHold by rememberUpdatedState(onHold)
    val seekStepMs = seekStepSeconds * 1_000L
    var controlsVisible by remember { mutableStateOf(true) }
    var interactions by remember { mutableIntStateOf(0) }
    var scrubMs by remember { mutableStateOf<Long?>(null) }
    var skip by remember { mutableStateOf<Skip?>(null) }
    // Pinch to zoom, fullscreen only (as on YouTube): fill the screen, cropping, or fit it whole.
    var zoomLabel by remember { mutableStateOf<Int?>(null) }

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
            .fillMaxSize()
            .pointerInput(player, showControls, seekStepSeconds, onHold != null) {
                if (!showControls) return@pointerInput
                detectTapGestures(
                    onPress = {
                        tryAwaitRelease()
                        if (holding) {
                            holding = false
                            currentOnHold?.invoke(false)
                        }
                    },
                    onLongPress = if (onHold == null) {
                        null
                    } else {
                        {
                            holding = true
                            controlsVisible = false
                            currentOnHold?.invoke(true)
                        }
                    },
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
                    onZoomToFill(zoomIn)
                    zoomLabel = if (zoomIn) R.string.feature_watch_zoom_fill else R.string.feature_watch_zoom_fit
                }
            },
    ) {
        if (captions.isNotEmpty() && isLoaded) {
            CaptionText(captions, state, Modifier.align(Alignment.BottomCenter).padding(bottom = if (controlsVisible) 56.dp else 12.dp))
        }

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

        AnimatedVisibility(
            visible = holding,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 16.dp),
        ) {
            HoldIndicator(holdSpeed)
        }

        AnimatedVisibility(visible = showControls && controlsVisible && upNext == null, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
            Controls(
                state = state,
                player = player,
                title = title,
                skipRanges = skipRanges,
                chapters = chapters,
                storyboard = storyboard,
                onPreciseSeek = onPreciseSeek,
                onCaptions = onCaptions,
                captionsOn = captionsOn,
                isLoaded = isLoaded,
                scrubMs = scrubMs,
                isFullscreen = isFullscreen,
                onBack = if (isFullscreen) onToggleFullscreen else onBack,
                onSettings = onSettings,
                onToggleFullscreen = onToggleFullscreen,
                onPrevious = onPrevious,
                onNext = onNext,
                onScrub = { scrubMs = it },
                onSeek = {
                    player.seekTo(it)
                    interactions++
                },
                onInteraction = { interactions++ },
            )
        }

        if ((state.isBuffering || !isLoaded) && !controlsVisible && showControls) {
            CircularProgressIndicator(color = Color.White, modifier = Modifier.align(Alignment.Center))
        }

        if (showControls && (!isFullscreen || fullscreenProgressLine) && !controlsVisible && isLoaded && !state.isLive && state.durationMs > 0) {
            // Thin progress line while the controls are hidden; in fullscreen only when asked for.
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

        if (upNext != null && showControls) UpNextOverlay(upNext, onPlayNext, onCancelNext)

        state.error?.takeIf { showControls && isLoaded }?.let { error ->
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

@Composable
private fun Controls(
    state: PlayerUiState,
    player: Player,
    title: String?,
    skipRanges: List<SkipRange>,
    chapters: List<Chapter>,
    storyboard: Storyboard?,
    onPreciseSeek: ((Long) -> Unit)?,
    onCaptions: (() -> Unit)?,
    captionsOn: Boolean,
    isLoaded: Boolean,
    scrubMs: Long?,
    isFullscreen: Boolean,
    onBack: () -> Unit,
    onSettings: (() -> Unit)?,
    onToggleFullscreen: () -> Unit,
    onPrevious: (() -> Unit)?,
    onNext: (() -> Unit)?,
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
            if (onCaptions != null) {
                IconButton(onClick = onCaptions) {
                    Icon(
                        if (captionsOn) Icons.Filled.ClosedCaption else Icons.Outlined.ClosedCaptionOff,
                        stringResource(R.string.feature_watch_captions),
                        tint = Color.White,
                    )
                }
            }
            if (onSettings != null) {
                IconButton(onClick = onSettings) {
                    Icon(Icons.Outlined.Settings, stringResource(R.string.feature_watch_player_settings), tint = Color.White)
                }
            }
        }

        if (scrubMs != null) {
            if (onPreciseSeek != null) {
                Text(
                    stringResource(R.string.feature_watch_precise_hint),
                    color = Color.White,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 52.dp),
                )
            }
        } else {
            CenterControls(state, player, isLoaded, onPrevious, onNext, onInteraction, Modifier.align(Alignment.Center))
        }

        // Bottom: time, fullscreen, seek bar.
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
        ) {
            val duration = state.durationMs
            if (scrubMs != null && storyboard != null && duration > 0) {
                ScrubPreview(
                    storyboard,
                    scrubMs,
                    Modifier.align(BiasAlignment.Horizontal(2f * scrubMs / duration - 1)),
                )
            }
            val chapter = chapters.lastOrNull { it.startSeconds * 1000L <= (scrubMs ?: state.positionMs) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!isLoaded) {
                    // Times of the video before this one.
                } else if (state.isLive) {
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
                Text(
                    text = if (chapter != null && isLoaded) "  ·  ${chapter.title}" else "",
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onToggleFullscreen) {
                    Icon(
                        if (isFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                        stringResource(if (isFullscreen) R.string.feature_watch_exit_fullscreen else R.string.feature_watch_fullscreen),
                        tint = Color.White,
                    )
                }
            }
            if (isLoaded && !state.isLive && state.durationMs > 0) {
                SeekBar(
                    positionMs = state.positionMs,
                    bufferedMs = state.bufferedMs,
                    durationMs = state.durationMs,
                    skipRanges = skipRanges,
                    chapters = chapters,
                    onScrub = onScrub,
                    onSeek = onSeek,
                    onPullUp = onPreciseSeek,
                    modifier = Modifier.padding(bottom = if (isFullscreen) 16.dp else 0.dp),
                )
            }
        }
    }
}

/** As on YouTube: previous video, play/pause (or spinner / replay), next video. */
@Composable
private fun CenterControls(
    state: PlayerUiState,
    player: Player,
    isLoaded: Boolean,
    onPrevious: (() -> Unit)?,
    onNext: (() -> Unit)?,
    onInteraction: () -> Unit,
    modifier: Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(40.dp),
        modifier = modifier,
    ) {
        IconButton(onClick = { onPrevious?.invoke() }, enabled = onPrevious != null) {
            Icon(Icons.Filled.SkipPrevious, stringResource(R.string.feature_watch_previous), tint = Color.White, modifier = Modifier.size(36.dp))
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(64.dp)
                .background(Color.Black.copy(alpha = 0.35f), CircleShape),
        ) {
            when {
                !isLoaded || (state.isBuffering && !state.isPlaying) -> CircularProgressIndicator(color = Color.White, modifier = Modifier.size(40.dp))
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
        IconButton(onClick = { onNext?.invoke() }, enabled = onNext != null) {
            Icon(
                Icons.Filled.SkipNext,
                stringResource(R.string.feature_watch_next),
                tint = if (onNext != null) Color.White else Color.White.copy(alpha = 0.38f),
                modifier = Modifier.size(36.dp),
            )
        }
    }
}

private data class Skip(val forward: Boolean, val seconds: Int)

/** "2× ▶▶" with the arrows pulsing in turn, as YouTube shows while the video is held. */
@Composable
private fun HoldIndicator(speed: Float) {
    val pulse = rememberInfiniteTransition(label = "hold")
    val phase by pulse.animateFloat(
        initialValue = 0f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
        label = "arrows",
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
            .padding(start = 14.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
    ) {
        Text(speedLabel(speed), color = Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        repeat(2) { arrow ->
            val lit = phase.toInt() == arrow
            Icon(
                Icons.Filled.PlayArrow,
                contentDescription = null,
                tint = Color.White.copy(alpha = if (lit) 1f else 0.4f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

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

