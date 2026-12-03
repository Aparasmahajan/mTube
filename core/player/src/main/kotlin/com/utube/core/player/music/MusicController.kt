package com.utube.core.player.music

import com.utube.core.player.SessionPlayerHost
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

enum class RepeatMode { OFF, ALL, ONE }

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

    /** Replaces the queue with [tracks] and plays from [startIndex]. */
    fun play(tracks: List<MusicTrack>, startIndex: Int = 0, shuffle: Boolean = false)

    /** Plays [track] now and keeps going with its radio, as YouTube Music does for a single song. */
    fun startRadio(track: MusicTrack)

    /**
     * Plays a YouTube Music queue: an album or playlist ([playlistId]), starting at [videoId] when
     * given. Mixes (`RD…` ids) keep extending like a radio.
     */
    fun playQueue(playlistId: String, videoId: String? = null, shuffle: Boolean = false)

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
