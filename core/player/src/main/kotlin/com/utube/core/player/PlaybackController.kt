package com.utube.core.player

import androidx.media3.common.Player
import com.utube.core.extractor.model.ResolvedVideo
import com.utube.core.extractor.model.Thumbnail
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Owns the single app-wide player. Screens attach [player] to a view and tell the controller
 * what to play; they never create or release players themselves. [PlaybackService] publishes the
 * same player as a media session, so it keeps playing in the background and in the mini-player.
 *
 * Main thread only.
 */
interface PlaybackController : SessionPlayerHost {

    /** Attach this to a `PlayerView`. Don't release it. */
    override val player: Player

    /** Id of the loaded video, or null when nothing is loaded. */
    val currentVideoId: StateFlow<String?>

    val quality: StateFlow<QualityState>

    /** What is loaded, for the mini-player; null when nothing is. */
    val nowPlaying: StateFlow<NowPlaying?>

    /** Playback failures, tagged with the video they happened on. */
    val errors: SharedFlow<PlaybackFailure>

    /** Segments skipped automatically (see [setSkipRanges]). */
    val skips: SharedFlow<SkipEvent>

    /**
     * Loads [video] and starts playback at [startPositionMs].
     *
     * @throws com.utube.core.extractor.ExtractorException.NoPlayableStreams if no stream
     *   combination can be played.
     */
    fun play(video: ResolvedVideo, startPositionMs: Long = 0, playWhenReady: Boolean = true)

    /** Plays a downloaded file (offline). */
    fun playFile(nowPlaying: NowPlaying, path: String, startPositionMs: Long = 0)

    /** Pins playback to [quality], or returns to automatic selection when null. */
    fun setQuality(quality: VideoQuality?)

    /** Current playback speed (1 = normal). It stays the same from one video to the next. */
    val speed: StateFlow<Float>

    /**
     * Plays at [speed], from [MIN_SPEED] to [MAX_SPEED], keeping the voice's pitch. Above
     * [MAX_AUDIO_SPEED] the sound is switched off: the player can't time-stretch audio that fast.
     */
    fun setSpeed(speed: Float)

    /** Parts of [videoId] to jump over whenever it plays (SponsorBlock). */
    fun setSkipRanges(videoId: String, ranges: List<SkipRange>)

    /** Ids of videos that played to their end, unless the sleep timer was set to stop there. */
    val ended: SharedFlow<String>

    /** When playback pauses by itself; null when no timer is set. */
    val sleepTimer: StateFlow<SleepTimer?>

    /** Sets, replaces or (with null) turns off the sleep timer. */
    fun setSleepTimer(timer: SleepTimer?)

    fun currentPositionMs(): Long

    fun pause()

    /** Stops playback and unloads the current video. */
    override fun stop()
}

sealed interface SleepTimer {
    /** Pauses once this much time has passed. */
    data class After(val minutes: Int) : SleepTimer

    /** Stops after the current video: nothing plays next. */
    data object EndOfVideo : SleepTimer
}

/** The sleep timers offered, in minutes. */
val SLEEP_TIMER_MINUTES = listOf(10, 15, 20, 30, 45, 60)

const val MIN_SPEED = 0.25f
const val MAX_SPEED = 10f

/** The fastest the player can speed up audio (ExoPlayer's Sonic time-stretcher); faster plays muted. */
const val MAX_AUDIO_SPEED = 8f

/**
 * A video quality as users know it. [height] is the short side of the frame, so a vertical
 * 1080×1920 Short is "1080p" like YouTube labels it.
 */
data class VideoQuality(val height: Int, val frameRate: Int = 0) : Comparable<VideoQuality> {
    val label: String get() = if (frameRate > 30) "${height}p$frameRate" else "${height}p"

    override fun compareTo(other: VideoQuality): Int =
        compareValuesBy(this, other, VideoQuality::height, VideoQuality::frameRate)
}

data class QualityState(
    /** Qualities this device can play for the current video, best first. */
    val available: List<VideoQuality> = emptyList(),
    /** The user's manual choice; null means automatic. */
    val selected: VideoQuality? = null,
    /** What is on screen right now. */
    val playing: VideoQuality? = null,
)

data class PlaybackFailure(
    val videoId: String,
    val message: String,
    /** HTTP 403 from googlevideo: usually expired or rejected stream URLs, fixed by re-resolving. */
    val isForbidden: Boolean,
)

data class NowPlaying(
    val videoId: String,
    val title: String,
    val channelName: String,
    val thumbnails: List<Thumbnail>,
)
