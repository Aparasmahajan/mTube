package com.utube.feature.watch.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Player
import com.utube.core.extractor.model.Storyboard
import com.utube.core.ui.format.formatDuration
import com.utube.feature.watch.R
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex

/**
 * Precise seeking, as on YouTube: the video's frames in a strip to slide under a fixed line, with
 * the paused video following along, and buttons to go a single frame back or forward. Play goes on
 * from the frame picked; closing goes back to where the video was.
 */
@Composable
internal fun FilmStrip(player: Player, storyboard: Storyboard, startMs: Long, durationMs: Long, onDone: () -> Unit) {
    val wasPlaying = remember { player.playWhenReady }
    val originMs = remember { player.currentPosition }
    // Not the very end: there the video is over, and the next one would start.
    val lastMs = (durationMs - END_MARGIN_MS).coerceAtLeast(0)
    var positionMs by remember { mutableLongStateOf(startMs.coerceIn(0, lastMs)) }

    LaunchedEffect(player) {
        player.pause()
        snapshotFlow { positionMs }.conflate().collect {
            player.seekTo(it)
            delay(SEEK_EVERY_MS)
        }
    }
    fun finish(atMs: Long, play: Boolean) {
        player.seekTo(atMs)
        if (play) player.play()
        onDone()
    }
    BackHandler { finish(originMs, wasPlaying) }

    val scope = rememberCoroutineScope()
    val cellWidth = CELL_HEIGHT * storyboard.frameWidth / storyboard.frameHeight
    val scale = with(LocalDensity.current) { StripScale(cellWidth.roundToPx(), storyboard.frameDurationMs) }
    val start = remember { scale.placeOf(positionMs) }
    val listState = rememberLazyListState(start.index, start.offsetPx)
    LaunchedEffect(listState, scale) {
        snapshotFlow { StripScale.Place(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset) }.collect { place ->
            // Pixels are coarser than frames: a frame step moves the strip less than it can show.
            val slidTo = scale.positionOf(place)
            if (abs(slidTo - positionMs) > 2 * scale.msPerPixel) positionMs = slidTo.coerceIn(0, lastMs)
        }
    }
    fun step(frames: Int) {
        positionMs = (positionMs + frames * player.frameMs()).coerceIn(0, lastMs)
        scope.launch { scale.placeOf(positionMs).let { listState.scrollToItem(it.index, it.offsetPx) } }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(0.3f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f)))
            // Taps beside the buttons don't reach the player.
            .pointerInput(Unit) { detectTapGestures {} },
    ) {
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
                StripButton(Icons.Filled.Close, R.string.feature_watch_precise_cancel) { finish(originMs, wasPlaying) }
                Spacer(Modifier.weight(1f))
                StripButton(Icons.AutoMirrored.Filled.KeyboardArrowLeft, R.string.feature_watch_frame_back) { step(-1) }
                Text(
                    preciseTime(positionMs),
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.testTag(PRECISE_TIME_TAG),
                )
                StripButton(Icons.AutoMirrored.Filled.KeyboardArrowRight, R.string.feature_watch_frame_forward) { step(1) }
                Spacer(Modifier.weight(1f))
                StripButton(Icons.Filled.PlayArrow, R.string.feature_watch_precise_play) { finish(positionMs, play = true) }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val loading = remember { Mutex() }
                val count = scale.frameCount(storyboard.totalCount, durationMs)
                // Half the width on both sides, so the first and last frame reach the line.
                LazyRow(state = listState, contentPadding = PaddingValues(horizontal = maxWidth / 2), modifier = Modifier.testTag(FILM_STRIP_TAG)) {
                    items(count) { index ->
                        StoryboardFrame(
                            storyboard,
                            index.toLong() * storyboard.frameDurationMs,
                            Modifier.width(cellWidth).height(CELL_HEIGHT).background(Color.DarkGray),
                            loading,
                        )
                    }
                }
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .size(3.dp, CELL_HEIGHT + 8.dp)
                        .background(Color.White, RoundedCornerShape(2.dp)),
                )
            }
        }
    }
}

@Composable
private fun StripButton(icon: ImageVector, label: Int, onClick: () -> Unit) {
    IconButton(onClick = onClick) { Icon(icon, stringResource(label), tint = Color.White) }
}

/** How the strip's pixels and the video's time relate: one storyboard frame per cell. */
internal data class StripScale(val cellPx: Int, val frameDurationMs: Int) {
    /** The cell under the line, and how much of it has passed the line. */
    data class Place(val index: Int, val offsetPx: Int)

    val msPerPixel: Float get() = frameDurationMs.toFloat() / cellPx

    fun positionOf(place: Place): Long = place.index.toLong() * frameDurationMs + (place.offsetPx * msPerPixel).roundToLong()

    fun placeOf(positionMs: Long) = Place(
        index = (positionMs / frameDurationMs).toInt(),
        offsetPx = (positionMs % frameDurationMs / msPerPixel).roundToInt().coerceAtMost(cellPx - 1),
    )

    /** Storyboards can go on past the end of the video. */
    fun frameCount(total: Int, durationMs: Long): Int =
        ((durationMs + frameDurationMs - 1) / frameDurationMs).coerceIn(1, total.coerceAtLeast(1).toLong()).toInt()
}

/** "1:05.4": tenths too, since the strip moves in less than seconds. */
internal fun preciseTime(positionMs: Long): String = "${formatDuration(positionMs / 1000)}.${positionMs % 1000 / 100}"

/** How long one frame of the playing video lasts; 30 a second when it doesn't say. */
private fun Player.frameMs(): Long {
    val video = currentTracks.groups.firstOrNull { it.type == C.TRACK_TYPE_VIDEO && it.isSelected } ?: return DEFAULT_FRAME_MS
    val format = (0 until video.length).firstOrNull(video::isTrackSelected)?.let(video::getTrackFormat)
    val rate = format?.frameRate?.takeIf { it != Format.NO_VALUE.toFloat() && it > 0 } ?: return DEFAULT_FRAME_MS
    return (1000 / rate).roundToLong().coerceAtLeast(1)
}

internal const val FILM_STRIP_TAG = "filmStrip"
internal const val PRECISE_TIME_TAG = "preciseTime"

private val CELL_HEIGHT = 56.dp
private const val DEFAULT_FRAME_MS = 33L
private const val END_MARGIN_MS = 500L

/** The player finishes one seek before the next, or it would show nothing while sliding. */
private const val SEEK_EVERY_MS = 120L
