package com.utube.core.data.model

import com.utube.core.extractor.music.MusicItem
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/** A song as another app or service names it. */
@Serializable
data class ImportSong(
    /** Empty when only the id is known. */
    val title: String,
    /** All of them, however the source joins them. */
    val artists: String,
    val durationSeconds: Int? = null,
    val videoId: String? = null,
    /** Given when it comes from YouTube, where there's nothing left to look for. Not saved: the id finds it again. */
    @Transient val song: MusicItem.Song? = null,
)

/** A playlist found behind a link or in a file; [isCutOff] when the source may have left out its end. */
@Serializable
data class ImportList(val name: String, val songs: List<ImportSong>, val isCutOff: Boolean = false)

/** How far an import is. What has been found so far is already in the library. */
@Serializable
data class ImportProgress(
    /** Of the playlist being worked on. */
    val name: String,
    val done: Int,
    val total: Int,
    val added: Int = 0,
    val missing: List<ImportSong> = emptyList(),
    /** The playlists made for it. */
    val playlistIds: List<Long> = emptyList(),
    val isCutOff: Boolean = false,
    val status: Status = Status.RUNNING,
) {
    enum class Status {
        RUNNING,
        PAUSED,

        /** Paused by itself: YouTube can't be reached. */
        NO_CONNECTION,

        /** Paused by itself: YouTube takes the searches for a robot's. It gets over that, but not at once. */
        REFUSED,
        DONE,
    }
}
