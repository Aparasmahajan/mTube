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
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "subscriptions")
internal data class SubscriptionEntity(
    @PrimaryKey val channelId: String,
    val name: String,
    val avatarUrl: String?,
    val subscribedAt: Long,
)

/** Latest uploads of subscribed channels, refreshed from their RSS feeds. */
@Entity(tableName = "feed", indices = [Index("channelId"), Index("uploadedAt")])
internal data class FeedEntity(
    @PrimaryKey val videoId: String,
    val channelId: String,
    val channelName: String?,
    val title: String,
    val thumbnailUrl: String?,
    val uploadedAt: Long,
    val viewCount: Long?,
)

@Entity(tableName = "history", indices = [Index("watchedAt")])
internal data class HistoryEntity(
    @PrimaryKey val videoId: String,
    val title: String,
    val channelName: String?,
    val channelId: String?,
    val thumbnailUrl: String?,
    val durationSeconds: Long?,
    val positionMs: Long,
    val watchedAt: Long,
)

@Entity(tableName = "playlists")
internal data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(tableName = "playlist_items", primaryKeys = ["playlistId", "videoId"], indices = [Index("videoId")])
internal data class PlaylistItemEntity(
    val playlistId: Long,
    val videoId: String,
    val position: Int,
    val title: String,
    val channelName: String?,
    val channelId: String?,
    val thumbnailUrl: String?,
    val durationSeconds: Long?,
    val addedAt: Long,
)

internal data class PlaylistRow(
    val id: Long,
    val name: String,
    val updatedAt: Long,
    val videoCount: Int,
    val thumbnailUrl: String?,
)

@Dao
internal interface SubscriptionDao {
    @Query("SELECT * FROM subscriptions ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<SubscriptionEntity>>

    @Query("SELECT * FROM subscriptions")
    suspend fun all(): List<SubscriptionEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM subscriptions WHERE channelId = :channelId)")
    fun observeIsSubscribed(channelId: String): Flow<Boolean>

    @Upsert
    suspend fun upsert(entities: List<SubscriptionEntity>)

    @Query("DELETE FROM subscriptions WHERE channelId = :channelId")
    suspend fun delete(channelId: String)

    @Query("SELECT * FROM feed ORDER BY uploadedAt DESC LIMIT :limit")
    fun observeFeed(limit: Int): Flow<List<FeedEntity>>

    @Upsert
    suspend fun upsertFeed(items: List<FeedEntity>)

    @Query("DELETE FROM feed WHERE channelId = :channelId")
    suspend fun deleteFeedOf(channelId: String)

    @Query("DELETE FROM feed WHERE uploadedAt < :before")
    suspend fun deleteFeedBefore(before: Long)
}

@Dao
internal interface HistoryDao {
    @Query("SELECT * FROM history ORDER BY watchedAt DESC LIMIT :limit")
    fun observe(limit: Int): Flow<List<HistoryEntity>>

    @Query("SELECT videoId, positionMs, durationSeconds FROM history WHERE durationSeconds > 0 AND positionMs > 0")
    fun observePositions(): Flow<List<PositionRow>>

    @Query("SELECT * FROM history WHERE videoId = :videoId")
    suspend fun get(videoId: String): HistoryEntity?

    @Upsert
    suspend fun upsert(entity: HistoryEntity)

    /** Adds entries whose video isn't in the history yet; returns -1 for each one skipped. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertNew(entities: List<HistoryEntity>): List<Long>

    @Query("UPDATE history SET positionMs = :positionMs WHERE videoId = :videoId")
    suspend fun updatePosition(videoId: String, positionMs: Long)

    @Query("DELETE FROM history WHERE videoId = :videoId")
    suspend fun delete(videoId: String)

    @Query("DELETE FROM history")
    suspend fun clear()
}

internal data class PositionRow(val videoId: String, val positionMs: Long, val durationSeconds: Long)

@Dao
internal interface PlaylistDao {
    @Query(
        """
        SELECT p.id, p.name, p.updatedAt,
            (SELECT COUNT(*) FROM playlist_items i WHERE i.playlistId = p.id) AS videoCount,
            (SELECT i.thumbnailUrl FROM playlist_items i WHERE i.playlistId = p.id ORDER BY i.position LIMIT 1) AS thumbnailUrl
        FROM playlists p
        ORDER BY p.id = 1 DESC, p.updatedAt DESC
        """,
    )
    fun observePlaylists(): Flow<List<PlaylistRow>>

    @Query("SELECT * FROM playlists WHERE id = :id")
    fun observePlaylist(id: Long): Flow<PlaylistEntity?>

    @Query("SELECT * FROM playlist_items WHERE playlistId = :playlistId ORDER BY position")
    fun observeItems(playlistId: Long): Flow<List<PlaylistItemEntity>>

    @Query("SELECT playlistId FROM playlist_items WHERE videoId = :videoId")
    fun observePlaylistsContaining(videoId: String): Flow<List<Long>>

    @Query("SELECT COALESCE(MAX(position), -1) FROM playlist_items WHERE playlistId = :playlistId")
    suspend fun lastPosition(playlistId: Long): Int

    @Insert
    suspend fun insertPlaylist(entity: PlaylistEntity): Long

    @Upsert
    suspend fun upsertItem(entity: PlaylistItemEntity)

    @Query("DELETE FROM playlist_items WHERE playlistId = :playlistId AND videoId = :videoId")
    suspend fun deleteItem(playlistId: Long, videoId: String)

    @Query("UPDATE playlists SET updatedAt = :at WHERE id = :id")
    suspend fun touch(id: Long, at: Long)

    @Query("UPDATE playlists SET name = :name, updatedAt = :at WHERE id = :id")
    suspend fun rename(id: Long, name: String, at: Long)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deletePlaylist(id: Long)

    @Query("DELETE FROM playlist_items WHERE playlistId = :id")
    suspend fun deleteItemsOf(id: Long)

    @Transaction
    suspend fun delete(id: Long) {
        deleteItemsOf(id)
        deletePlaylist(id)
    }
}

@Database(
    entities = [SubscriptionEntity::class, FeedEntity::class, HistoryEntity::class, PlaylistEntity::class, PlaylistItemEntity::class],
    version = 1,
    exportSchema = false,
)
internal abstract class LibraryDatabase : RoomDatabase() {
    abstract fun subscriptions(): SubscriptionDao
    abstract fun history(): HistoryDao
    abstract fun playlists(): PlaylistDao
}
