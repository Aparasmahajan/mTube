package com.utube.core.data.repository

import com.utube.core.data.db.CollectionEntity
import com.utube.core.data.db.MusicDao
import com.utube.core.data.db.QueueStateEntity
import com.utube.core.data.db.SongEntity
import com.utube.core.data.db.SongPlaylistEntity
import com.utube.core.data.model.MusicPlaylist
import com.utube.core.data.model.SavedQueue
import com.utube.core.extractor.model.Thumbnail
import com.utube.core.extractor.music.AlbumRef
import com.utube.core.extractor.music.ArtistCredit
import com.utube.core.extractor.music.MusicItem
import com.utube.core.extractor.music.artistsText
import com.utube.core.extractor.music.artworkUrl
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** The music app's library: likes, playlists, saved albums and artists, and history. All on the phone. */
interface MusicLibraryRepository {
    /** Last liked first. */
    val likedSongs: Flow<List<MusicItem.Song>>

    val likedIds: Flow<Set<String>>

    /** Songs that never come up again by themselves. */
    val dislikedIds: Flow<Set<String>>

    /** What's been played over and over, most played first. */
    val mostPlayed: Flow<List<MusicItem.Song>>

    /** Last played first. */
    val history: Flow<List<MusicItem.Song>>

    val playlists: Flow<List<MusicPlaylist>>

    /** Saved albums, artists and YouTube Music playlists, last saved first. */
    val saved: Flow<List<MusicItem>>

    fun playlistSongs(id: Long): Flow<List<MusicItem.Song>>

    fun playlistsContaining(videoId: String): Flow<Set<Long>>

    /** Liking a song takes back a dislike. */
    suspend fun setLiked(song: MusicItem.Song, liked: Boolean)

    /** Disliking a song takes it out of the liked ones. */
    suspend fun setDisliked(song: MusicItem.Song, disliked: Boolean)

    suspend fun createPlaylist(name: String): Long

    suspend fun renamePlaylist(id: Long, name: String)

    suspend fun deletePlaylist(id: Long)

    suspend fun addToPlaylist(id: Long, songs: List<MusicItem.Song>)

    suspend fun removeFromPlaylist(id: Long, videoId: String)

    /** Keeps an album, artist or playlist ([item]) in the library, or takes it out. Songs are liked instead. */
    suspend fun setSaved(item: MusicItem, saved: Boolean)

    suspend fun recordPlay(song: MusicItem.Song)

    suspend fun removeFromHistory(videoId: String)

    suspend fun clearHistory()

    suspend fun queue(): SavedQueue?

    suspend fun saveQueue(queue: SavedQueue)
}

@Singleton
internal class DefaultMusicLibraryRepository @Inject constructor(private val dao: MusicDao) : MusicLibraryRepository {

    override val likedSongs = dao.observeLiked().map { songs -> songs.map { it.toSong() } }

    override val likedIds = dao.observeLikedIds().map { it.toSet() }

    override val dislikedIds = dao.observeDislikedIds().map { it.toSet() }

    override val mostPlayed = dao.observeMostPlayed(OFTEN, MOST_PLAYED_LIMIT).map { songs -> songs.map { it.toSong() } }

    override val history = dao.observeHistory(HISTORY_LIMIT).map { songs -> songs.map { it.toSong() } }

    override val playlists = dao.observePlaylists().map { rows -> rows.map { MusicPlaylist(it.id, it.name, it.songCount, it.artworkUrl) } }

    override val saved = dao.observeCollections().map { rows -> rows.mapNotNull { it.toItem() } }

    override fun playlistSongs(id: Long) = dao.observePlaylistSongs(id).map { songs -> songs.map { it.toSong() } }

    override fun playlistsContaining(videoId: String) = dao.observePlaylistsContaining(videoId).map { it.toSet() }

    override suspend fun setLiked(song: MusicItem.Song, liked: Boolean) {
        dao.insertNew(listOf(song.toEntity()))
        dao.rate(song.videoId, liked = if (liked) System.currentTimeMillis() else null, disliked = null)
    }

    override suspend fun setDisliked(song: MusicItem.Song, disliked: Boolean) {
        dao.insertNew(listOf(song.toEntity()))
        dao.rate(song.videoId, liked = null, disliked = if (disliked) System.currentTimeMillis() else null)
    }

    override suspend fun createPlaylist(name: String) =
        dao.insertPlaylist(SongPlaylistEntity(name = name.trim(), updatedAt = System.currentTimeMillis()))

    override suspend fun renamePlaylist(id: Long, name: String) = dao.renamePlaylist(id, name.trim(), System.currentTimeMillis())

    override suspend fun deletePlaylist(id: Long) = dao.deletePlaylist(id)

    override suspend fun addToPlaylist(id: Long, songs: List<MusicItem.Song>) {
        dao.insertNew(songs.map { it.toEntity() })
        songs.forEach { dao.appendToPlaylist(id, it.videoId) }
        dao.touchPlaylist(id, System.currentTimeMillis())
    }

    override suspend fun removeFromPlaylist(id: Long, videoId: String) {
        dao.removeFromPlaylist(id, videoId)
        dao.touchPlaylist(id, System.currentTimeMillis())
    }

    override suspend fun setSaved(item: MusicItem, saved: Boolean) {
        val entity = item.toCollection() ?: return
        if (saved) dao.saveCollection(entity) else dao.deleteCollection(entity.browseId)
    }

    override suspend fun recordPlay(song: MusicItem.Song) {
        dao.insertNew(listOf(song.toEntity()))
        dao.played(song.videoId, System.currentTimeMillis())
    }

    override suspend fun removeFromHistory(videoId: String) = dao.forgetPlay(videoId)

    override suspend fun clearHistory() = dao.forgetPlays()

    override suspend fun queue(): SavedQueue? {
        val state = dao.queueState() ?: return null
        val songs = dao.queueSongs().map { it.toSong() }
        if (songs.isEmpty()) return null
        return SavedQueue(songs, state.currentIndex.coerceIn(songs.indices), state.positionMs)
    }

    /** Saved every few seconds while playing, so the songs are written only when they change. */
    override suspend fun saveQueue(queue: SavedQueue) {
        val state = QueueStateEntity(currentIndex = queue.currentIndex, positionMs = queue.positionMs)
        val ids = queue.songs.map { it.videoId }
        if (ids == savedIds) return dao.saveQueueState(state)
        dao.replaceQueue(queue.songs.map { it.toEntity() }, state)
        savedIds = ids
    }

    @Volatile
    private var savedIds: List<String>? = null

    private companion object {
        const val HISTORY_LIMIT = 200
        const val MOST_PLAYED_LIMIT = 100

        /** Plays that make a song one of the most played. */
        const val OFTEN = 2
    }
}

internal fun MusicItem.Song.toEntity() = SongEntity(
    videoId = videoId,
    title = title,
    artists = artistsText,
    artistId = artists.firstNotNullOfOrNull { it.id },
    album = album?.name,
    albumId = album?.id,
    artworkUrl = thumbnails.artworkUrl(ARTWORK_SIZE),
    durationSeconds = durationSeconds,
    isVideo = isVideo,
)

internal fun SongEntity.toSong() = MusicItem.Song(
    videoId = videoId,
    title = title,
    artists = if (artists.isEmpty()) emptyList() else listOf(ArtistCredit(artistId, artists)),
    album = album?.let { name -> albumId?.let { AlbumRef(it, name) } },
    durationSeconds = durationSeconds,
    thumbnails = artworkUrl.toThumbnails(),
    isVideo = isVideo,
)

private fun String?.toThumbnails() = listOfNotNull(this?.let { Thumbnail(it, ARTWORK_SIZE, ARTWORK_SIZE) })

private const val ALBUM = "album"
private const val ARTIST = "artist"
private const val PLAYLIST = "playlist"

private fun MusicItem.toCollection(): CollectionEntity? {
    val now = System.currentTimeMillis()
    val artwork = thumbnails.artworkUrl(ARTWORK_SIZE)
    return when (this) {
        is MusicItem.Song -> null
        is MusicItem.Album -> CollectionEntity(browseId, ALBUM, title, artists.joinToString(", ") { it.name }, artwork, now)
        is MusicItem.Artist -> CollectionEntity(browseId, ARTIST, title, subtitle, artwork, now)
        is MusicItem.Playlist -> CollectionEntity(browseId, PLAYLIST, title, subtitle, artwork, now)
    }
}

internal fun CollectionEntity.toItem(): MusicItem? {
    val thumbnails = artworkUrl.toThumbnails()
    return when (kind) {
        ALBUM -> MusicItem.Album(browseId, title, subtitle?.takeIf { it.isNotEmpty() }?.let { listOf(ArtistCredit(null, it)) }.orEmpty(), null, thumbnails, null)
        ARTIST -> MusicItem.Artist(browseId, title, subtitle, thumbnails)
        PLAYLIST -> MusicItem.Playlist(browseId, title, subtitle, thumbnails)
        else -> null
    }
}

private const val ARTWORK_SIZE = 544

