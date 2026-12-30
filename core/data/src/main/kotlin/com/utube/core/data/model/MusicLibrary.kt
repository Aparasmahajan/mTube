package com.utube.core.data.model

import com.utube.core.extractor.music.MusicItem

/** A playlist made on this phone. */
data class MusicPlaylist(val id: Long, val name: String, val songCount: Int, val artworkUrl: String?)

/** The queue to pick up again when the app opens. */
data class SavedQueue(val songs: List<MusicItem.Song>, val currentIndex: Int, val positionMs: Long)

/** Home shelves made from what's been played on this phone. */
data class MusicPicks(
    /** New songs in the style of what's been played, different each time. */
    val quickPicks: List<MusicItem.Song> = emptyList(),
    val listenAgain: List<MusicItem.Song> = emptyList(),
    /** What's gone back to most: songs played over and over, and albums, artists and playlists kept. */
    val speedDial: List<MusicItem> = emptyList(),
)
