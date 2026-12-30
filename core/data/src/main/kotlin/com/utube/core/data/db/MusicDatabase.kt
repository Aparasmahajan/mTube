package com.utube.core.data.db

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/** Every song the music library knows, with what happened to it on this phone. */
@Entity(tableName = "songs", indices = [Index("likedAt"), Index("playedAt")])
internal data class SongEntity(
    @PrimaryKey val videoId: String,
    val title: String,
    val artists: String,
    val artistId: String?,
    val album: String?,
    val albumId: String?,
    val artworkUrl: String?,
    val durationSeconds: Int?,
    val isVideo: Boolean,
    val likedAt: Long? = null,
    val playedAt: Long? = null,
    val playCount: Int = 0,
    /** When Quick picks last offered it. */
    val offeredAt: Long? = null,
    val dislikedAt: Long? = null,
)

@Entity(tableName = "playlists")
internal data class SongPlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val updatedAt: Long,
)

@Entity(tableName = "playlist_songs", primaryKeys = ["playlistId", "videoId"], indices = [Index("videoId")])
internal data class PlaylistSongEntity(val playlistId: Long, val videoId: String, val position: Int)

/** An album, artist or YouTube Music playlist kept in the library. */
@Entity(tableName = "collections")
internal data class CollectionEntity(
    @PrimaryKey val browseId: String,
    val kind: String,
    val title: String,
    val subtitle: String?,
    val artworkUrl: String?,
    val savedAt: Long,
)

/** The queue as it was when the app was last used. */
@Entity(tableName = "queue")
internal data class QueueEntity(@PrimaryKey val position: Int, val videoId: String)

@Entity(tableName = "queue_state")
internal data class QueueStateEntity(@PrimaryKey val id: Int = 0, val currentIndex: Int, val positionMs: Long)

internal data class SongPlaylistRow(val id: Long, val name: String, val songCount: Int, val artworkUrl: String?)

@Dao
internal interface MusicDao {
    @Query("SELECT * FROM songs WHERE likedAt IS NOT NULL ORDER BY likedAt DESC")
    fun observeLiked(): Flow<List<SongEntity>>

    @Query("SELECT videoId FROM songs WHERE likedAt IS NOT NULL")
    fun observeLikedIds(): Flow<List<String>>

    @Query("SELECT * FROM songs WHERE playedAt IS NOT NULL ORDER BY playedAt DESC LIMIT :limit")
    fun observeHistory(limit: Int): Flow<List<SongEntity>>

    /** Songs that keep being played, most played first. */
    @Query("SELECT * FROM songs WHERE playCount >= :plays AND dislikedAt IS NULL ORDER BY playCount DESC, playedAt DESC LIMIT :limit")
    fun observeMostPlayed(plays: Int, limit: Int): Flow<List<SongEntity>>

    @Query("SELECT videoId FROM songs WHERE dislikedAt IS NOT NULL")
    fun observeDislikedIds(): Flow<List<String>>

    /** A song is liked, disliked or neither. */
    @Query("UPDATE songs SET likedAt = :liked, dislikedAt = :disliked WHERE videoId = :videoId")
    suspend fun rate(videoId: String, liked: Long?, disliked: Long?)

    @Query("SELECT videoId FROM songs WHERE offeredAt >= :since OR playedAt >= :since")
    suspend fun offeredOrPlayedSince(since: Long): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertNew(songs: List<SongEntity>)

    @Query("UPDATE songs SET playedAt = :at, playCount = playCount + 1 WHERE videoId = :videoId")
    suspend fun played(videoId: String, at: Long)

    @Query("UPDATE songs SET offeredAt = :at WHERE videoId IN (:videoIds)")
    suspend fun offered(videoIds: List<String>, at: Long)

    @Query("UPDATE songs SET playedAt = NULL, playCount = 0 WHERE videoId = :videoId")
    suspend fun forgetPlay(videoId: String)

    @Query("UPDATE songs SET playedAt = NULL, playCount = 0")
    suspend fun forgetPlays()

    /** Drops songs nothing refers to any more. */
    @Query(
        """
        DELETE FROM songs WHERE likedAt IS NULL AND dislikedAt IS NULL AND playedAt IS NULL AND (offeredAt IS NULL OR offeredAt < :before)
            AND videoId NOT IN (SELECT videoId FROM playlist_songs) AND videoId NOT IN (SELECT videoId FROM queue)
        """,
    )
    suspend fun prune(before: Long)

    @Query(
        """
        SELECT p.id, p.name,
            (SELECT COUNT(*) FROM playlist_songs i WHERE i.playlistId = p.id) AS songCount,
            (SELECT s.artworkUrl FROM playlist_songs i JOIN songs s ON s.videoId = i.videoId
                WHERE i.playlistId = p.id ORDER BY i.position LIMIT 1) AS artworkUrl
        FROM playlists p ORDER BY p.updatedAt DESC
        """,
    )
    fun observePlaylists(): Flow<List<SongPlaylistRow>>

    @Query("SELECT s.* FROM playlist_songs i JOIN songs s ON s.videoId = i.videoId WHERE i.playlistId = :id ORDER BY i.position")
    fun observePlaylistSongs(id: Long): Flow<List<SongEntity>>

    @Query("SELECT playlistId FROM playlist_songs WHERE videoId = :videoId")
    fun observePlaylistsContaining(videoId: String): Flow<List<Long>>

    @Insert
    suspend fun insertPlaylist(playlist: SongPlaylistEntity): Long

    @Query("UPDATE playlists SET name = :name, updatedAt = :at WHERE id = :id")
    suspend fun renamePlaylist(id: Long, name: String, at: Long)

    @Query("UPDATE playlists SET updatedAt = :at WHERE id = :id")
    suspend fun touchPlaylist(id: Long, at: Long)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deletePlaylistRow(id: Long)

    @Query("DELETE FROM playlist_songs WHERE playlistId = :id")
    suspend fun deletePlaylistSongs(id: Long)

    @Transaction
    suspend fun deletePlaylist(id: Long) {
        deletePlaylistSongs(id)
        deletePlaylistRow(id)
    }

    /** At the end; a song already in the playlist stays where it is. */
    @Query(
        """
        INSERT OR IGNORE INTO playlist_songs (playlistId, videoId, position)
        SELECT :id, :videoId, COALESCE(MAX(position), -1) + 1 FROM playlist_songs WHERE playlistId = :id
        """,
    )
    suspend fun appendToPlaylist(id: Long, videoId: String)

    @Query("DELETE FROM playlist_songs WHERE playlistId = :id AND videoId = :videoId")
    suspend fun removeFromPlaylist(id: Long, videoId: String)

    @Query("SELECT * FROM collections ORDER BY savedAt DESC")
    fun observeCollections(): Flow<List<CollectionEntity>>

    @Upsert
    suspend fun saveCollection(collection: CollectionEntity)

    @Query("DELETE FROM collections WHERE browseId = :browseId")
    suspend fun deleteCollection(browseId: String)

    @Query("SELECT s.* FROM queue q JOIN songs s ON s.videoId = q.videoId ORDER BY q.position")
    suspend fun queueSongs(): List<SongEntity>

    @Query("SELECT * FROM queue_state WHERE id = 0")
    suspend fun queueState(): QueueStateEntity?

    @Query("DELETE FROM queue")
    suspend fun clearQueue()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQueue(entries: List<QueueEntity>)

    @Upsert
    suspend fun saveQueueState(state: QueueStateEntity)

    @Transaction
    suspend fun replaceQueue(songs: List<SongEntity>, state: QueueStateEntity) {
        insertNew(songs)
        clearQueue()
        insertQueue(songs.mapIndexed { index, song -> QueueEntity(index, song.videoId) })
        saveQueueState(state)
    }
}

/** The music app's library, kept apart from the video app's tables. */
@Database(
    entities = [
        SongEntity::class, SongPlaylistEntity::class, PlaylistSongEntity::class, CollectionEntity::class,
        QueueEntity::class, QueueStateEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
internal abstract class MusicDatabase : RoomDatabase() {
    abstract fun music(): MusicDao
}

/** Adds dislikes. */
internal val MUSIC_MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) = db.execSQL("ALTER TABLE songs ADD COLUMN dislikedAt INTEGER")
}
