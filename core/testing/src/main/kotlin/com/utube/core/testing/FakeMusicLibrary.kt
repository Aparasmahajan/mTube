package com.utube.core.testing

import com.utube.core.data.model.MusicPicks
import com.utube.core.data.model.MusicPlaylist
import com.utube.core.data.model.SavedQueue
import com.utube.core.data.repository.MusicLibraryRepository
import com.utube.core.data.repository.MusicPicksRepository
import com.utube.core.data.repository.SamplesRepository
import com.utube.core.extractor.music.MusicItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

class FakeMusicLibraryRepository : MusicLibraryRepository {
    override val likedSongs = MutableStateFlow<List<MusicItem.Song>>(emptyList())
    override val likedIds: Flow<Set<String>> = likedSongs.map { songs -> songs.mapTo(mutableSetOf()) { it.videoId } }
    override val dislikedIds = MutableStateFlow<Set<String>>(emptySet())
    override val mostPlayed = MutableStateFlow<List<MusicItem.Song>>(emptyList())
    override val history = MutableStateFlow<List<MusicItem.Song>>(emptyList())
    override val saved = MutableStateFlow<List<MusicItem>>(emptyList())

    private val names = MutableStateFlow<Map<Long, String>>(emptyMap())
    val contents = MutableStateFlow<Map<Long, List<MusicItem.Song>>>(emptyMap())
    var savedQueue: SavedQueue? = null

    override val playlists: Flow<List<MusicPlaylist>> = contents.map { all ->
        all.map { (id, songs) -> MusicPlaylist(id, names.value[id].orEmpty(), songs.size, null) }
    }

    override fun playlistSongs(id: Long) = contents.map { it[id].orEmpty() }

    override fun playlistsContaining(videoId: String) =
        contents.map { all -> all.filterValues { songs -> songs.any { it.videoId == videoId } }.keys }

    override suspend fun setLiked(song: MusicItem.Song, liked: Boolean) = likedSongs.update { songs ->
        val others = songs.filter { it.videoId != song.videoId }
        if (liked) listOf(song) + others else others
    }.also { if (liked) dislikedIds.update { it - song.videoId } }

    override suspend fun setDisliked(song: MusicItem.Song, disliked: Boolean) {
        if (disliked) likedSongs.update { songs -> songs.filter { it.videoId != song.videoId } }
        dislikedIds.update { if (disliked) it + song.videoId else it - song.videoId }
    }

    override suspend fun createPlaylist(name: String): Long {
        val id = (names.value.keys.maxOrNull() ?: 0) + 1
        names.update { it + (id to name) }
        contents.update { it + (id to emptyList()) }
        return id
    }

    override suspend fun renamePlaylist(id: Long, name: String) {
        names.update { it + (id to name) }
        contents.update { it.toMap() }
    }

    override suspend fun deletePlaylist(id: Long) = contents.update { it - id }

    override suspend fun addToPlaylist(id: Long, songs: List<MusicItem.Song>) =
        contents.update { it + (id to (it[id].orEmpty() + songs).distinctBy { song -> song.videoId }) }

    override suspend fun removeFromPlaylist(id: Long, videoId: String) =
        contents.update { it + (id to it[id].orEmpty().filter { song -> song.videoId != videoId }) }

    override suspend fun setSaved(item: MusicItem, saved: Boolean) =
        this.saved.update { items -> if (saved) listOf(item) + (items - item) else items - item }

    override suspend fun recordPlay(song: MusicItem.Song) = history.update { listOf(song) + (it - song) }

    override suspend fun removeFromHistory(videoId: String) = history.update { songs -> songs.filter { it.videoId != videoId } }

    override suspend fun clearHistory() = history.update { emptyList() }

    override suspend fun queue() = savedQueue

    override suspend fun saveQueue(queue: SavedQueue) {
        savedQueue = queue
    }
}

class FakeMusicPicksRepository(var picks: MusicPicks = MusicPicks()) : MusicPicksRepository {
    var requests = 0

    override suspend fun picks(): MusicPicks {
        requests++
        return picks
    }
}

class FakeSamplesRepository : SamplesRepository {
    /** One list per call. */
    val answers = ArrayDeque<List<MusicItem.Song>>()
    var error: Throwable? = null
    val shown = mutableListOf<String>()

    override suspend fun more(listed: Set<String>): List<MusicItem.Song> {
        error?.let { throw it }
        return answers.removeFirstOrNull().orEmpty().filter { it.videoId !in listed }
    }

    override suspend fun markShown(videoId: String) {
        shown += videoId
    }
}
