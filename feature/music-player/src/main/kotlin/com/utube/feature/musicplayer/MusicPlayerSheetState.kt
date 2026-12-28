package com.utube.feature.musicplayer

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.MutatorMutex
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlin.math.sign

/** How far the player is open: a bar above the navigation at 0, the whole screen at 1, anything between under a finger. */
@Stable
class MusicPlayerSheetState internal constructor(open: Boolean) {
    var fraction by mutableFloatStateOf(if (open) 1f else 0f)
        internal set

    /** Pixels dragged past an end: down on the bar (closing it) or up on the open player (what's next). */
    internal var over by mutableFloatStateOf(0f)

    val isOpen: Boolean get() = fraction > 0.5f

    private val mutex = MutatorMutex()

    suspend fun open() = settle(1f)

    suspend fun collapse() = settle(0f)

    /** Holds the sheet where it is when a finger catches it. */
    internal suspend fun stop() = mutex.mutate(MutatePriority.UserInput) {}

    /** Follows a finger moving by [delta] pixels, where opening takes [range]. */
    internal fun drag(delta: Float, range: Float) {
        var rest = delta
        if (over != 0f) {
            val next = over + rest
            if (sign(next) == sign(over)) {
                over = next
                return
            }
            over = 0f
            rest = next
        }
        val wanted = fraction - rest / range
        fraction = wanted.coerceIn(0f, 1f)
        over = (fraction - wanted) * range
    }

    /** Where letting go at [velocity] (pixels a second, down is positive) sends the sheet. */
    internal fun target(velocity: Float, flingVelocity: Float): Float = when {
        velocity > flingVelocity -> 0f
        velocity < -flingVelocity -> 1f
        else -> if (isOpen) 1f else 0f
    }

    internal suspend fun settle(target: Float, velocity: Float = 0f) = mutex.mutate {
        over = 0f
        animate(fraction, target, velocity, spring(stiffness = Spring.StiffnessMediumLow, visibilityThreshold = 0.001f)) { value, _ ->
            fraction = value.coerceIn(0f, 1f)
        }
    }
}

@Composable
fun rememberMusicPlayerSheetState(): MusicPlayerSheetState =
    rememberSaveable(saver = Saver(save = { it.isOpen }, restore = { MusicPlayerSheetState(it) })) { MusicPlayerSheetState(false) }
