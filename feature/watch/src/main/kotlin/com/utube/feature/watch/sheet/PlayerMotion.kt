package com.utube.feature.watch.sheet

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** The player's moving parts. Read them while drawing, not while composing, to stay smooth. */
@Stable
internal class PlayerMotion {
    /** 1 for the open page, 0 for the floating player. */
    val progress = Animatable(1f)

    /** 0 while the player is below the screen, 1 once it's there. */
    val appear = Animatable(0f)

    /** The floating player's distance from its corner. */
    val miniDrag = Animatable(Offset.Zero, Offset.VectorConverter)
    var corner by mutableStateOf(Corner.BOTTOM_END)

    val isOpen by derivedStateOf { progress.value > 0.98f }
    /** A little before it floats, so its buttons can fade in. */
    val isLanding by derivedStateOf { progress.value < 0.2f }
    val isFloating by derivedStateOf { progress.value < 0.02f }

    suspend fun enter(expanded: Boolean) {
        if (appear.value == 0f) progress.snapTo(if (expanded) 1f else 0f)
        appear.animateTo(1f, tween(ENTER_MS, easing = FastOutSlowInEasing))
    }

    suspend fun reset() {
        appear.snapTo(0f)
        miniDrag.snapTo(Offset.Zero)
        corner = Corner.BOTTOM_END
    }

    suspend fun settle(expanded: Boolean, velocity: Float = progress.velocity) {
        progress.animateTo(if (expanded) 1f else 0f, spring(Spring.DampingRatioNoBouncy, SETTLE_STIFFNESS), velocity)
    }

    suspend fun leave() {
        appear.animateTo(0f, tween(LEAVE_MS))
    }

    /** Lets go of the floating player: it glides to the nearest corner. */
    suspend fun dropMini(geometry: PlayerGeometry, to: Corner, velocity: Offset) {
        val position = geometry.resting(corner) + miniDrag.value
        miniDrag.snapTo(position - geometry.resting(to))
        corner = to
        miniDrag.animateTo(Offset.Zero, spring(MINI_DAMPING, Spring.StiffnessMediumLow), velocity)
    }

    private companion object {
        const val ENTER_MS = 300
        const val LEAVE_MS = 180
        const val SETTLE_STIFFNESS = 500f
        const val MINI_DAMPING = 0.8f
    }
}

/**
 * Drags on the open player. Down shrinks it under the finger, towards the floating player; let go
 * early and it springs back. Up goes full screen; in full screen, up asks for suggestions and
 * down leaves it.
 *
 * The video this sits on is scaled and moves with the finger, so distances are scaled back to the
 * screen's and added up instead of read off its coordinates.
 */
internal fun Modifier.openPlayerDrag(
    motion: PlayerMotion,
    scope: CoroutineScope,
    enabled: Boolean,
    isFullscreen: Boolean,
    geometry: () -> PlayerGeometry,
    onFullscreen: (Boolean) -> Unit,
    onSuggestions: (Boolean) -> Unit,
    suggestionsShown: () -> Boolean,
    onSettled: (expanded: Boolean) -> Unit,
): Modifier = pointerInput(enabled, isFullscreen) {
    if (!enabled) return@pointerInput
    val threshold = SWIPE_THRESHOLD.toPx()
    val fling = FLING_VELOCITY.toPx()
    awaitEachGesture {
        val first = awaitFirstDown(requireUnconsumed = false)
        val start = awaitTouchSlopOrCancellation(first.id) { change, over ->
            if (abs(over.y) >= abs(over.x)) change.consume()
        } ?: return@awaitEachGesture

        val travel = geometry().travel(motion.corner)
        val from = motion.progress.value
        val tracker = VelocityTracker().apply { addPosition(start.uptimeMillis, Offset.Zero) }
        var total = 0f
        val completed = drag(start.id) { change ->
            val scale = if (isFullscreen) 1f else geometry().at(motion.progress.value, motion.corner, Offset.Zero).scale
            total += change.positionChange().y * scale
            tracker.addPosition(change.uptimeMillis, Offset(0f, total))
            change.consume()
            if (!isFullscreen) scope.launch { motion.progress.snapTo((from - total / travel).coerceIn(0f, 1f)) }
        }
        val velocity = if (completed) tracker.calculateVelocity().y else 0f
        val down = completed && (velocity > fling || (total > threshold && velocity > -fling))
        val up = completed && (velocity < -fling || (total < -threshold && velocity < fling))
        if (isFullscreen) {
            when {
                up && total < 0 -> onSuggestions(true)
                down && total > 0 && suggestionsShown() -> onSuggestions(false)
                down && total > 0 -> onFullscreen(false)
            }
            return@awaitEachGesture
        }
        if (up && total < 0) onFullscreen(true)
        val expanded = !(down && total > 0)
        scope.launch { motion.settle(expanded, -velocity / travel) }
        onSettled(expanded)
    }
}

/** Drags on the floating player: to any corner, or off the bottom to close it. */
internal fun Modifier.floatingPlayerDrag(
    motion: PlayerMotion,
    scope: CoroutineScope,
    geometry: () -> PlayerGeometry,
    onDismiss: () -> Unit,
): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val first = awaitFirstDown(requireUnconsumed = false)
        val start = awaitTouchSlopOrCancellation(first.id) { change, _ -> change.consume() } ?: return@awaitEachGesture
        val from = motion.miniDrag.value
        val tracker = VelocityTracker().apply { addPosition(start.uptimeMillis, Offset.Zero) }
        var total = Offset.Zero
        drag(start.id) { change ->
            total += change.positionChange()
            tracker.addPosition(change.uptimeMillis, total)
            change.consume()
            scope.launch { motion.miniDrag.snapTo(from + total) }
        }
        val velocity = tracker.calculateVelocity().toOffset()
        val current = geometry()
        val thrownTo = current.resting(motion.corner) + from + total + velocity * THROW_SECONDS
        if (current.isDismissed(motion.corner, thrownTo)) {
            onDismiss()
        } else {
            scope.launch { motion.dropMini(current, current.nearest(thrownTo), velocity) }
        }
    }
}

private fun Velocity.toOffset() = Offset(x, y)

private val SWIPE_THRESHOLD = 72.dp
private val FLING_VELOCITY = 600.dp // per second
private const val THROW_SECONDS = 0.12f
