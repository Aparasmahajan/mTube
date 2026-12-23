package com.utube.feature.watch.sheet

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.util.lerp

/** Where the floating player rests. */
internal enum class Corner(val isEnd: Boolean, val isBottom: Boolean) {
    TOP_START(false, false),
    TOP_END(true, false),
    BOTTOM_START(false, true),
    BOTTOM_END(true, true),
}

/**
 * Where the video is on screen, in pixels, from the open page (progress 1) to a floating corner
 * (progress 0). The video is always laid out at its open size and scaled down from there, so
 * moving it costs no layout.
 */
internal data class PlayerGeometry(
    val width: Float,
    val height: Float,
    /** Top of the video when open: below the status bar. */
    val top: Float,
    val videoHeight: Float,
    val miniWidth: Float,
    val margin: Float,
    /** The floating player stays between these: below the app bar and above the bottom bar. */
    val miniTop: Float,
    val miniBottom: Float,
) {
    data class Placement(val x: Float, val y: Float, val scale: Float)

    val miniScale: Float get() = miniWidth / width
    val miniHeight: Float get() = videoHeight * miniScale

    fun resting(corner: Corner): Offset = Offset(
        x = if (corner.isEnd) width - miniWidth - margin else margin,
        y = if (corner.isBottom) miniBottom - miniHeight - margin else miniTop + margin,
    )

    /** How far the finger travels between open and floating. */
    fun travel(corner: Corner): Float = (resting(corner).y - top).coerceAtLeast(height / 3)

    fun at(progress: Float, corner: Corner, drag: Offset): Placement {
        val mini = resting(corner) + drag
        return Placement(
            x = lerp(mini.x, 0f, progress),
            y = lerp(mini.y, top, progress),
            scale = lerp(miniScale, 1f, progress),
        )
    }

    /** The corner nearest to a floating player whose top left is at [position]. */
    fun nearest(position: Offset): Corner {
        val end = position.x + miniWidth / 2 > width / 2
        val bottom = position.y + miniHeight / 2 > (miniTop + miniBottom) / 2
        return Corner.entries.first { it.isEnd == end && it.isBottom == bottom }
    }

    /** Whether a player let go at [position] was thrown off the bottom of the screen. */
    fun isDismissed(from: Corner, position: Offset): Boolean =
        from.isBottom && position.y > resting(from).y + miniHeight / 2
}
