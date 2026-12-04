package com.utube.core.ui.gesture

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.launch

/**
 * Swipes in the style of YouTube's players. A drag past a threshold, or a quick fling, in a
 * direction that has a callback calls it. Drags along an axis with no callbacks, and drags a child
 * takes first (a seek bar, a list), are left alone, so taps, double-taps and scrolling still work.
 *
 * With [follow], the content moves with the finger (only towards directions that have a callback)
 * and springs back when released.
 */
fun Modifier.swipeGestures(
    enabled: Boolean = true,
    follow: Boolean = false,
    onSwipeUp: (() -> Unit)? = null,
    onSwipeDown: (() -> Unit)? = null,
    onSwipeLeft: (() -> Unit)? = null,
    onSwipeRight: (() -> Unit)? = null,
): Modifier = composed {
    val up by rememberUpdatedState(onSwipeUp)
    val downward by rememberUpdatedState(onSwipeDown)
    val left by rememberUpdatedState(onSwipeLeft)
    val right by rememberUpdatedState(onSwipeRight)
    val vertical = onSwipeUp != null || onSwipeDown != null
    val horizontal = onSwipeLeft != null || onSwipeRight != null

    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    var offsetAxis by remember { mutableStateOf(Orientation.Vertical) }
    val density = LocalDensity.current
    val threshold = with(density) { SWIPE_THRESHOLD.toPx() }
    val flingVelocity = with(density) { FLING_VELOCITY.toPx() }

    val layer = if (follow) {
        Modifier.graphicsLayer {
            if (offsetAxis == Orientation.Vertical) translationY = offset.value else translationX = offset.value
        }
    } else {
        Modifier
    }

    then(layer).pointerInput(enabled, vertical, horizontal, follow, threshold, flingVelocity) {
        if (!enabled || (!vertical && !horizontal)) return@pointerInput
        awaitEachGesture {
            val first = awaitFirstDown(requireUnconsumed = false)
            var axis: Orientation? = null
            val start = awaitTouchSlopOrCancellation(first.id) { change, over ->
                val isVertical = abs(over.y) >= abs(over.x)
                if (if (isVertical) vertical else horizontal) {
                    axis = if (isVertical) Orientation.Vertical else Orientation.Horizontal
                    change.consume()
                }
            } ?: return@awaitEachGesture
            val along = axis ?: return@awaitEachGesture
            fun Offset.component() = if (along == Orientation.Vertical) y else x
            val negative = if (along == Orientation.Vertical) up != null else left != null
            val positive = if (along == Orientation.Vertical) downward != null else right != null
            fun clamp(value: Float) = value.coerceIn(
                if (negative) Float.NEGATIVE_INFINITY else 0f,
                if (positive) Float.POSITIVE_INFINITY else 0f,
            )

            offsetAxis = along
            val tracker = VelocityTracker().apply { addPosition(start.uptimeMillis, start.position) }
            var total = 0f
            val completed = drag(start.id) { change ->
                total += change.positionChange().component()
                tracker.addPosition(change.uptimeMillis, change.position)
                change.consume()
                if (follow) scope.launch { offset.snapTo(clamp(total)) }
            }
            if (follow) scope.launch { offset.animateTo(0f) }
            if (!completed) return@awaitEachGesture

            val velocity = tracker.calculateVelocity().let { if (along == Orientation.Vertical) it.y else it.x }
            val towardsPositive = total > threshold || (total > 0 && velocity > flingVelocity)
            val towardsNegative = total < -threshold || (total < 0 && velocity < -flingVelocity)
            when {
                towardsPositive -> if (along == Orientation.Vertical) downward?.invoke() else right?.invoke()
                towardsNegative -> if (along == Orientation.Vertical) up?.invoke() else left?.invoke()
            }
        }
    }
}

private val SWIPE_THRESHOLD = 72.dp
private val FLING_VELOCITY = 600.dp // per second
