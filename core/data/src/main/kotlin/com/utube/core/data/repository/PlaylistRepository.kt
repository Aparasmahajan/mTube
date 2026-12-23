package com.utube.core.data.repository

import com.utube.core.data.db.PlaylistDao
import com.utube.core.data.db.PlaylistEntity
import com.utube.core.data.db.PlaylistItemEntity
import com.utube.core.data.model.Playlist
import com.utube.core.data.model.PlaylistItem
import com.utube.core.data.model.SavedVideo
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Local playlists, including the built-in Watch later. */
interface PlaylistRepository {
    val playlists: Flow<List<Playlist>>

    fun playlist(id: Long): Flow<Playlist?>

    fun items(playlistId: Long): Flow<List<PlaylistItem>>

    /** Ids of the playlists that contain [videoId]. */
    fun playlistsContaining(videoId: String): Flow<Set<Long>>

    suspend fun create(name: String): Long

    suspend fun rename(id: Long, name: String)

    /** The built-in playlists can't be deleted. */
    suspend fun delete(id: Long)

    suspend fun add(playlistId: Long, video: SavedVideo)

    suspend fun remove(playlistId: Long, videoId: String)
}

internal class DefaultPlaylistRepository @Inject constructor(
    private val dao: PlaylistDao,
) : PlaylistRepository {

    override val playlists: Flow<List<Playlist>> = dao.observePlaylists().map { rows ->
        rows.map { Playlist(it.id, it.name, it.videoCount, it.thumbnailUrl, Instant.ofEpochMilli(it.updatedAt)) }
    }

    override fun playlist(id: Long): Flow<Playlist?> = playlists.map { list -> list.firstOrNull { it.id == id } }

    override fun items(playlistId: Long): Flow<List<PlaylistItem>> = dao.observeItems(playlistId).map { list ->
        list.map {
            PlaylistItem(
                playlistId = it.playlistId,
                video = SavedVideo(it.videoId, it.title, it.channelName, it.channelId, it.thumbnailUrl, it.durationSeconds),
                position = it.position,
            )
        }
    }

    override fun playlistsContaining(videoId: String): Flow<Set<Long>> =
        dao.observePlaylistsContaining(videoId).map { it.toSet() }

    override suspend fun create(name: String): Long {
        val now = System.currentTimeMillis()
        return dao.insertPlaylist(PlaylistEntity(name = name.trim(), createdAt = now, updatedAt = now))
    }

    override suspend fun rename(id: Long, name: String) = dao.rename(id, name.trim(), System.currentTimeMillis())

    override suspend fun delete(id: Long) {
        if (id != Playlist.WATCH_LATER_ID && id != Playlist.LIKED_ID) dao.delete(id)
    }

    override suspend fun add(playlistId: Long, video: SavedVideo) {
        val now = System.currentTimeMillis()
        dao.upsertItem(
            PlaylistItemEntity(
                playlistId = playlistId,
                videoId = video.videoId,
                position = dao.lastPosition(playlistId) + 1,
                title = video.title,
                channelName = video.channelName,
                channelId = video.channelId,
                thumbnailUrl = video.thumbnailUrl,
                durationSeconds = video.durationSeconds,
                addedAt = now,
            ),
        )
        dao.touch(playlistId, now)
    }

    override suspend fun remove(playlistId: Long, videoId: String) {
        dao.deleteItem(playlistId, videoId)
        dao.touch(playlistId, System.currentTimeMillis())
    }
}
