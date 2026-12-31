package com.utube.core.download.db

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.utube.core.download.Download
import com.utube.core.download.DownloadState
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "downloads")
internal data class DownloadEntity(
    @PrimaryKey val videoId: String,
    val title: String,
    val channelName: String,
    val thumbnailUrl: String?,
    val durationSeconds: Long?,
    val qualityLabel: String,
    val height: Int?,
    val state: String,
    val downloadedBytes: Long,
    val totalBytes: Long?,
    val filePath: String?,
    val createdAt: Long,
    val error: String?,
    val album: String? = null,
    val artistId: String? = null,
    val albumId: String? = null,
    val artworkPath: String? = null,
    val folder: String? = null,
) {
    fun toModel() = Download(
        videoId = videoId,
        title = title,
        channelName = channelName,
        thumbnailUrl = thumbnailUrl,
        durationSeconds = durationSeconds,
        qualityLabel = qualityLabel,
        height = height,
        state = DownloadState.entries.firstOrNull { it.name == state } ?: DownloadState.FAILED,
        downloadedBytes = downloadedBytes,
        totalBytes = totalBytes,
        filePath = filePath,
        createdAt = createdAt,
        error = error,
        album = album,
        artistId = artistId,
        albumId = albumId,
        artworkPath = artworkPath,
        folder = folder,
    )
}

internal fun Download.toEntity() = DownloadEntity(
    videoId, title, channelName, thumbnailUrl, durationSeconds, qualityLabel, height,
    state.name, downloadedBytes, totalBytes, filePath, createdAt, error,
    album, artistId, albumId, artworkPath, folder,
)

@Dao
internal interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE videoId = :videoId")
    fun observe(videoId: String): Flow<DownloadEntity?>

    @Query("SELECT * FROM downloads WHERE videoId = :videoId")
    suspend fun get(videoId: String): DownloadEntity?

    @Upsert
    suspend fun upsert(entity: DownloadEntity)

    @Query("UPDATE downloads SET state = :state, downloadedBytes = :downloaded, totalBytes = :total, error = NULL WHERE videoId = :videoId")
    suspend fun updateProgress(videoId: String, state: String, downloaded: Long, total: Long?)

    @Query("UPDATE downloads SET state = 'DONE', filePath = :path, downloadedBytes = :size, totalBytes = :size, error = NULL WHERE videoId = :videoId")
    suspend fun markDone(videoId: String, path: String, size: Long)

    @Query("UPDATE downloads SET state = 'FAILED', error = :error WHERE videoId = :videoId")
    suspend fun markFailed(videoId: String, error: String)

    @Query("UPDATE downloads SET artworkPath = :path WHERE videoId = :videoId")
    suspend fun setArtwork(videoId: String, path: String)

    @Query("UPDATE downloads SET folder = :folder WHERE videoId = :videoId")
    suspend fun setFolder(videoId: String, folder: String)

    @Query("DELETE FROM downloads WHERE videoId = :videoId")
    suspend fun delete(videoId: String)
}

@Database(entities = [DownloadEntity::class], version = 3, exportSchema = false)
internal abstract class DownloadDatabase : RoomDatabase() {
    abstract fun downloads(): DownloadDao

    companion object {
        /** Version 2 adds song metadata and saved artwork; existing downloads keep working. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                listOf("album", "artistId", "albumId", "artworkPath").forEach { column ->
                    db.execSQL("ALTER TABLE downloads ADD COLUMN $column TEXT")
                }
            }
        }

        /** Version 3 adds the folder songs are saved in. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN folder TEXT")
            }
        }
    }
}
