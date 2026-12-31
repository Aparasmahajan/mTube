package com.utube.core.ui.component

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Which way a finger moves over the row. */
enum class SwipeDirection(internal val sign: Int) { RIGHT(1), LEFT(-1) }

/**
 * A list row that does something when swiped far enough in [direction], as in YouTube Music: [icon] and
 * [label] show behind it, and the phone buzzes once letting go will do it. [removes]: the row slides out
 * instead of back, for actions that take it off the list.
 */
@Composable
fun SwipeAction(
    direction: SwipeDirection,
    icon: ImageVector,
    label: String,
    color: Color,
    onSwiped: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    removes: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val currentOnSwiped by rememberUpdatedState(onSwiped)
    var width by remember { mutableIntStateOf(0) }
    /** Where the finger has the row; [settling] takes over once it's let go. */
    var dragged by remember { mutableFloatStateOf(0f) }
    var isPast by remember { mutableStateOf(false) }
    val settling = remember { Animatable(0f) }
    var isDragging by remember { mutableStateOf(false) }
    val offset = { if (isDragging) dragged else settling.value }

    Box(modifier.onSizeChanged { width = it.width }) {
        // Only while it can be seen: rows are usually see-through.
        if (isDragging || settling.value != 0f) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .matchParentSize()
                    .background(if (isPast) color else MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 24.dp),
            ) {
                val tint = if (isPast) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurfaceVariant
                if (direction == SwipeDirection.LEFT) Box(Modifier.weight(1f))
                Icon(icon, contentDescription = null, tint = tint)
                Text(label, style = MaterialTheme.typography.labelLarge, color = tint, maxLines = 1)
            }
        }
        Box(
            Modifier
                .graphicsLayer { translationX = offset() }
                .then(if (isDragging || settling.value != 0f) Modifier.background(MaterialTheme.colorScheme.surface) else Modifier)
                .draggable(
                    state = rememberDraggableState { amount ->
                        val next = dragged + amount
                        dragged = if (direction == SwipeDirection.RIGHT) next.coerceIn(0f, width.toFloat()) else next.coerceIn(-width.toFloat(), 0f)
                        val past = width > 0 && dragged * direction.sign > width * TRIGGER
                        if (past && !isPast) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        isPast = past
                    },
                    orientation = Orientation.Horizontal,
                    enabled = enabled,
                    onDragStarted = {
                        dragged = 0f
                        isPast = false
                        isDragging = true
                    },
                    onDragStopped = {
                        val from = dragged
                        val isDone = isPast
                        scope.launch {
                            settling.snapTo(from)
                            isDragging = false
                            if (isDone && removes) settling.animateTo(direction.sign * width.toFloat())
                            if (isDone) currentOnSwiped()
                            // By now a removed row is gone; one that's still here may show another song.
                            if (isDone && removes) {
                                delay(REMOVED_AFTER_MS)
                                settling.snapTo(0f)
                            } else {
                                settling.animateTo(0f)
                            }
                            isPast = false
                        }
                    },
                ),
            content = content,
        )
    }
}

/** How much of the row's width a swipe has to cover. */
private const val TRIGGER = 0.25f
private const val REMOVED_AFTER_MS = 400L
