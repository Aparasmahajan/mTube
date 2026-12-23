package com.utube.feature.watch.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.utube.core.extractor.model.Chapter
import com.utube.core.player.SkipRange
import com.utube.core.ui.theme.BrandRed

/**
 * Red seek bar with buffered range and a thumb. Tap jumps; dragging reports the scrub position
 * through [onScrub] and seeks on release.
 */
@Composable
internal fun SeekBar(
    positionMs: Long,
    bufferedMs: Long,
    durationMs: Long,
    skipRanges: List<SkipRange>,
    chapters: List<Chapter>,
    onScrub: (Long?) -> Unit,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var scrubMs by remember { mutableStateOf<Long?>(null) }
    val currentDuration by rememberUpdatedState(durationMs)
    val latestOnScrub by rememberUpdatedState(onScrub)
    val latestOnSeek by rememberUpdatedState(onSeek)

    fun at(x: Float, width: Int): Long =
        ((x / width.coerceAtLeast(1)).coerceIn(0f, 1f) * currentDuration).toLong()

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(24.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset -> latestOnSeek(at(offset.x, size.width)) }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        scrubMs = at(offset.x, size.width)
                        latestOnScrub(scrubMs)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        scrubMs = at(change.position.x, size.width)
                        latestOnScrub(scrubMs)
                    },
                    onDragEnd = {
                        scrubMs?.let(latestOnSeek)
                        scrubMs = null
                        latestOnScrub(null)
                    },
                    onDragCancel = {
                        scrubMs = null
                        latestOnScrub(null)
                    },
                )
            },
    ) {
        val duration = durationMs.coerceAtLeast(1).toFloat()
        val shown = scrubMs ?: positionMs
        val dragging = scrubMs != null
        val y = size.height / 2
        val stroke = (if (dragging) 5.dp else 3.dp).toPx()
        val played = size.width * (shown / duration).coerceIn(0f, 1f)
        val buffered = size.width * (bufferedMs / duration).coerceIn(0f, 1f)

        drawLine(Color.White.copy(alpha = 0.3f), Offset(0f, y), Offset(size.width, y), stroke, StrokeCap.Round)
        drawLine(Color.White.copy(alpha = 0.5f), Offset(0f, y), Offset(buffered, y), stroke, StrokeCap.Round)
        skipRanges.forEach { range ->
            val start = size.width * (range.startMs / duration).coerceIn(0f, 1f)
            val end = size.width * (range.endMs / duration).coerceIn(0f, 1f)
            drawLine(segmentColor(range.category), Offset(start, y), Offset(end, y), stroke)
        }
        drawLine(BrandRed, Offset(0f, y), Offset(played, y), stroke, StrokeCap.Round)
        // Chapters are gaps in the bar.
        chapters.forEach { chapter ->
            val x = size.width * (chapter.startSeconds * 1000 / duration)
            if (x > 0f && x < size.width) drawLine(Color.Black, Offset(x, y - stroke), Offset(x, y + stroke), 2.dp.toPx())
        }
        drawCircle(BrandRed, radius = (if (dragging) 9.dp else 6.dp).toPx(), center = Offset(played, y))
    }
}

/** SponsorBlock's own category colors, so segments look as they do in its browser extension. */
internal fun segmentColor(category: String): Color = when (category) {
    "sponsor" -> Color(0xFF00D400)
    "selfpromo" -> Color(0xFFFFFF00)
    "interaction" -> Color(0xFFCC00FF)
    "intro" -> Color(0xFF00FFFF)
    "outro" -> Color(0xFF0202ED)
    "preview" -> Color(0xFF008FD6)
    "music_offtopic" -> Color(0xFFFF9900)
    "filler" -> Color(0xFF7300FF)
    else -> Color(0xFFFFFFFF)
}
