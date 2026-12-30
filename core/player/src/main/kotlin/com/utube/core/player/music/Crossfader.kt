package com.utube.core.player.music

import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Fades the end of each song into the next one.
 *
 * ExoPlayer plays one song at a time. So a second player gets the last seconds of the song ready, and
 * takes over its sound at the moment [main] moves on to the next: from then on they play together, one
 * getting quieter and the other louder. To everything else (the queue, the notification, the car) the
 * next song has simply started a little early. Main thread only.
 */
@OptIn(UnstableApi::class)
internal class Crossfader(
    private val scope: CoroutineScope,
    private val main: ExoPlayer,
    private val newPlayer: () -> ExoPlayer,
    /** How loud a song plays apart from the fading. */
    private val levelOf: (MediaItem) -> Float,
    /** [gain] changed. */
    private val onGain: () -> Unit,
) {
    var seconds: Int = 0
        set(value) {
            field = value
            if (value == 0) release()
        }

    /** What [main]'s volume is multiplied by. */
    var gain: Float = 1f
        private set

    private var tail: ExoPlayer? = null

    /** The song [tail] holds the end of, or that it's no longer worth trying for. */
    private var ready: MediaItem? = null
    private var gaveUp = false

    /** [tail] has sounded, silently, and waits for [main] to reach the spot where it stopped. */
    private var isWarm = false
    private var watchJob: Job? = null
    private var fadeJob: Job? = null
    private var isHandingOver = false

    /** [main] started or stopped playing. */
    fun onPlayingChanged(isPlaying: Boolean) {
        watchJob?.cancel()
        if (isPlaying) watchJob = scope.launch { while (true) delay(lookAhead()) }
    }

    /** The listener (or the queue) went somewhere else: the old song has no business sounding on. */
    fun onJump() {
        if (isHandingOver) return
        fadeJob?.cancel()
        fadeJob = null
        dropTail()
        setGain(1f)
    }

    fun release() {
        onJump()
        tail?.release()
        tail = null
    }

    /** Does what's due and says when to look again, in ms. */
    private suspend fun lookAhead(): Long {
        if (seconds == 0 || fadeJob?.isActive == true) return IDLE_MS
        val item = main.currentMediaItem ?: return IDLE_MS
        val speed = main.playbackParameters.speed
        val fadeMs = seconds * 1_000L
        val untilFade = ((main.duration - main.currentPosition) / speed).toLong() - fadeMs
        if (!isWorthFading(item, fadeMs) || untilFade > READY_AHEAD_MS) {
            dropTail()
            return IDLE_MS
        }
        if (ready?.mediaId != item.mediaId) {
            ready = item
            // Too close to the end, after a jump: there's no time left to get ready.
            gaveUp = untilFade < LEAST_READY_MS
            if (!gaveUp) prepareTail(item, main.duration - (fadeMs * speed).toLong())
        }
        val tail = tail
        if (gaveUp || tail == null) return IDLE_MS
        if (!isWarm && tail.playbackState == Player.STATE_READY) warmUp(tail)
        // From the very spot where the tail goes on, so the song doesn't skip when it takes over.
        val untilTakeover = ((tail.currentPosition - main.currentPosition) / speed).toLong()
        if (untilTakeover > 0) return untilTakeover.coerceAtMost(if (isWarm) IDLE_MS / 2 else WARM_UP_LOOK_MS)
        if (untilTakeover < -LATE_MS || !isWarm) {
            // The song just runs to its end, as without a crossfade.
            giveUp(tail, "not ready in time")
            return IDLE_MS
        }
        fadeJob = scope.launch { fade(tail, item) }
        return IDLE_MS
    }

    private fun isWorthFading(item: MediaItem, fadeMs: Long): Boolean {
        val next = main.nextMediaItemIndex
        return next != C.INDEX_UNSET &&
            main.duration != C.TIME_UNSET && main.duration >= fadeMs * 3 &&
            main.repeatMode != Player.REPEAT_MODE_ONE && !main.pauseAtEndOfMediaItems &&
            // A music video fades badly without its picture.
            item.toTrack().pictureId == null && main.getMediaItemAt(next).toTrack().pictureId == null
    }

    private fun prepareTail(item: MediaItem, positionMs: Long) {
        val player = tail ?: newPlayer().also { tail = it }
        player.playWhenReady = false
        player.volume = 0f
        player.playbackParameters = main.playbackParameters
        player.skipSilenceEnabled = main.skipSilenceEnabled
        player.setMediaItem(item, positionMs)
        player.prepare()
    }

    /**
     * Plays a moment of [tail] without sound. Starting is slow the first time (it decodes its way to the
     * position and opens the audio output), and quick after this.
     */
    private suspend fun warmUp(tail: ExoPlayer) {
        try {
            isWarm = tail.playUntilMoving(WARM_UP_TIMEOUT_MS)
        } finally {
            tail.pause()
        }
    }

    /** Whether it did within [timeoutMs]. */
    private suspend fun ExoPlayer.playUntilMoving(timeoutMs: Long): Boolean {
        val from = currentPosition
        play()
        return withTimeoutOrNull(timeoutMs) { while (currentPosition < from + STARTED_MS) delay(10) } != null
    }

    private fun giveUp(tail: ExoPlayer, why: String) {
        Log.d("Crossfader", "No crossfade: $why")
        gaveUp = true
        tail.stop()
    }

    private suspend fun fade(tail: ExoPlayer, item: MediaItem) {
        // Silent until its sound is really coming out, so there's no gap when it takes over.
        val hasStarted = tail.playUntilMoving(START_TIMEOUT_MS)
        if (!hasStarted || main.currentMediaItem?.mediaId != item.mediaId) {
            giveUp(tail, "the end of the song didn't start")
            return
        }
        tail.volume = levelOf(item)
        setGain(0f)
        Log.d("Crossfader", "Fading out of ${item.mediaId}")
        isHandingOver = true
        main.seekToNextMediaItem()
        isHandingOver = false

        val length = (tail.duration - tail.currentPosition).coerceAtLeast(1)
        while (tail.playerError == null && tail.playbackState != Player.STATE_ENDED) {
            delay(STEP_MS)
            // Paused by the listener or by a call: both wait. The next song still loading doesn't stop the old one.
            val isHeld = !main.playWhenReady || main.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE
            tail.playWhenReady = !isHeld
            if (isHeld) continue
            val part = 1f - (tail.duration - tail.currentPosition).toFloat() / length
            tail.volume = levelOf(item) * fadeOut(part)
            setGain(fadeIn(part))
        }
        setGain(1f)
        dropTail()
    }

    private fun dropTail() {
        if (ready == null) return
        ready = null
        gaveUp = false
        isWarm = false
        tail?.run {
            stop()
            clearMediaItems()
        }
    }

    private fun setGain(value: Float) {
        if (gain == value) return
        gain = value
        onGain()
    }

    internal companion object {
        const val IDLE_MS = 1_000L
        const val STEP_MS = 40L

        /** Time to look the stream up again and load its end. */
        const val READY_AHEAD_MS = 12_000L
        const val LEAST_READY_MS = 1_500L
        const val LATE_MS = 250L
        const val WARM_UP_LOOK_MS = 100L
        const val WARM_UP_TIMEOUT_MS = 4_000L
        const val START_TIMEOUT_MS = 700L
        const val STARTED_MS = 40L

        /** Together the two are always equally loud. */
        fun fadeIn(part: Float): Float = sin(part.coerceIn(0f, 1f) * PI / 2).toFloat()
        fun fadeOut(part: Float): Float = cos(part.coerceIn(0f, 1f) * PI / 2).toFloat()
    }
}
