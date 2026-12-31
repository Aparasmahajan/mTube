package com.utube.core.player.music

import android.os.SystemClock
import com.utube.core.data.repository.MusicLibraryRepository
import com.utube.core.extractor.music.QueueFilter
import com.utube.core.player.SessionPlayerHost
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first

enum class RepeatMode { OFF, ALL, ONE }

/** When the music pauses by itself. */
sealed interface MusicSleepTimer {
    /** At this time on the clock that keeps running while the phone sleeps (`elapsedRealtime`). */
    data class At(val endsAtMs: Long) : MusicSleepTimer

    data object EndOfSong : MusicSleepTimer
}

/** What's coming out of the speaker, e.g. Opus at 160 kbps. */
data class AudioInfo(
    val codec: String,
    val kbps: Int?,
    /** The free catalogue it's from, and its page there; null for YouTube and downloads. */
    val source: String? = null,
    val page: String? = null,
)

data class MusicPlayerState(
    val queue: List<MusicTrack> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val shuffle: Boolean = false,
    val repeat: RepeatMode = RepeatMode.OFF,
    /** True while the queue keeps growing from a radio. */
    val isRadio: Boolean = false,
    /** A queue is being fetched (radio, album, playlist). */
    val isLoadingQueue: Boolean = false,
    /** How the radio can be steered ("Popular", "Discover"…); empty when it can't. */
    val filters: List<QueueFilter> = emptyList(),
    /** Whether songs that have a music video show it. */
    val videoMode: Boolean = false,
    val sleepTimer: MusicSleepTimer? = null,
    val audio: AudioInfo? = null,
    val speed: Float = 1f,
) {
    val current: MusicTrack? get() = queue.getOrNull(currentIndex)
}

/**
 * The music app's player: a queue of [MusicTrack]s whose streams are resolved as they come up,
 * with shuffle, repeat and endless radio. Main thread only.
 */
interface MusicController : SessionPlayerHost {
    val state: StateFlow<MusicPlayerState>

    /** Human-readable playback problems (a song that wouldn't load and was skipped). */
    val errors: SharedFlow<String>

    /**
     * Replaces the queue with [tracks] and plays from [startIndex]. [shuffle] turns shuffling on and starts
     * anywhere; without it, shuffling stays as the listener last left it.
     */
    fun play(tracks: List<MusicTrack>, startIndex: Int = 0, shuffle: Boolean = false)

    /** Plays [track] now and keeps going with its radio, as YouTube Music does for a single song. */
    fun startRadio(track: MusicTrack)

    /**
     * Plays a YouTube Music queue: an album or playlist ([playlistId]), starting at [videoId] when
     * given. Mixes (`RD…` ids) keep extending like a radio.
     */
    fun playQueue(playlistId: String, videoId: String? = null, shuffle: Boolean = false)

    /** Replaces what's up next in the current radio with songs for [filter]. */
    fun tuneRadio(filter: QueueFilter)

    /** Shows music videos in place of the cover, from the same moment on; off plays the songs alone. */
    fun setVideoMode(enabled: Boolean)

    /** Whether the picture is on screen. While it isn't, only the sound is downloaded. */
    fun setPictureVisible(visible: Boolean)

    /** Pauses after [minutes], fading out. */
    fun sleepAfter(minutes: Int) = sleepUntil(SystemClock.elapsedRealtime() + minutes * 60_000L)

    /** Pauses at [endsAtMs] on the `elapsedRealtime` clock, fading out. */
    fun sleepUntil(endsAtMs: Long)

    /** Pauses when the current song ends. */
    fun sleepAtEndOfSong()

    fun cancelSleep()

    /** Empties the queue for good. [stop] keeps it for the next time the app opens. */
    fun clear()

    /** Takes out everything after the current song, and lets a radio end with it. */
    fun clearUpNext()

    /** For songs and podcasts alike, until the app is closed. */
    fun setSpeed(speed: Float)

    fun playNext(track: MusicTrack)

    fun addToQueue(tracks: List<MusicTrack>)

    fun skipTo(index: Int)

    fun removeAt(index: Int)

    fun move(from: Int, to: Int)

    fun togglePlayPause()

    fun next()

    fun previous()

    fun seekTo(positionMs: Long)

    fun toggleShuffle()

    fun cycleRepeat()

    fun positionMs(): Long

    fun durationMs(): Long

    fun bufferedPositionMs(): Long
}

/** Likes the current song, or takes the like back. Says whether it's liked now. */
suspend fun MusicController.toggleCurrentLike(library: MusicLibraryRepository): Boolean {
    val song = state.value.current?.toSong() ?: return false
    val like = song.videoId !in library.likedIds.first()
    library.setLiked(song, like)
    return like
}

/** Dislikes the current song and goes on to the next, as YouTube Music does, or takes the dislike back. */
suspend fun MusicController.toggleCurrentDislike(library: MusicLibraryRepository) {
    val song = state.value.current?.toSong() ?: return
    val dislike = song.videoId !in library.dislikedIds.first()
    library.setDisliked(song, dislike)
    if (dislike && state.value.current?.videoId == song.videoId) next()
}
