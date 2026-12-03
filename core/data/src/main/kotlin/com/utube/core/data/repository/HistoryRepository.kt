package com.utube.core.data.repository

import com.utube.core.data.db.HistoryDao
import com.utube.core.data.db.HistoryEntity
import com.utube.core.data.io.ImportedWatch
import com.utube.core.data.model.HistoryEntry
import com.utube.core.data.model.SavedVideo
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Watch history and resume positions, kept on the device. Paused by the "pause history" setting. */
interface HistoryRepository {
    fun history(limit: Int = 500): Flow<List<HistoryEntry>>

    /** Watched fraction (0..1) per video id, for the red bar under thumbnails. */
    val progress: Flow<Map<String, Float>>

    /** Called when a video starts playing. */
    suspend fun record(video: SavedVideo)

    suspend fun savePosition(videoId: String, positionMs: Long)

    /**
     * Where to resume [videoId], or 0 to start over: nothing saved, only the first seconds watched,
     * or watched to (nearly) the end.
     */
    suspend fun resumePosition(videoId: String): Long

    suspend fun remove(videoId: String)

    suspend fun clear()

    /**
     * Adds an imported watch history (Google Takeout). Videos already in the history keep what
     * was recorded here. Returns how many were added. Not affected by "pause history": importing
     * is an explicit action.
     */
    suspend fun import(watches: List<ImportedWatch>): Int
}

internal class DefaultHistoryRepository @Inject constructor(
    private val dao: HistoryDao,
    private val preferences: UserPreferencesRepository,
) : HistoryRepository {

    override fun history(limit: Int): Flow<List<HistoryEntry>> = dao.observe(limit).map { list ->
        list.map { HistoryEntry(it.toSavedVideo(), Instant.ofEpochMilli(it.watchedAt), it.positionMs) }
    }

    override val progress: Flow<Map<String, Float>> = dao.observePositions().map { rows ->
        rows.associate { it.videoId to (it.positionMs / (it.durationSeconds * 1000f)).coerceIn(0f, 1f) }
    }

    override suspend fun record(video: SavedVideo) {
        if (isPaused()) return
        val existing = dao.get(video.videoId)
        dao.upsert(
            HistoryEntity(
                videoId = video.videoId,
                title = video.title,
                channelName = video.channelName,
                channelId = video.channelId,
                thumbnailUrl = video.thumbnailUrl,
                durationSeconds = video.durationSeconds ?: existing?.durationSeconds,
                positionMs = existing?.positionMs ?: 0,
                watchedAt = System.currentTimeMillis(),
            ),
        )
    }

    override suspend fun savePosition(videoId: String, positionMs: Long) {
        if (isPaused()) return
        dao.updatePosition(videoId, positionMs)
    }

    override suspend fun resumePosition(videoId: String): Long {
        val entry = dao.get(videoId) ?: return 0
        return resumeFrom(entry.positionMs, entry.durationSeconds)
    }

    override suspend fun remove(videoId: String) = dao.delete(videoId)

    override suspend fun clear() = dao.clear()

    override suspend fun import(watches: List<ImportedWatch>): Int {
        val rows = watches.map { watch ->
            HistoryEntity(
                videoId = watch.videoId,
                title = watch.title,
                channelName = watch.channelName,
                channelId = watch.channelId,
                thumbnailUrl = "https://i.ytimg.com/vi/${watch.videoId}/mqdefault.jpg",
                durationSeconds = null,
                positionMs = 0,
                watchedAt = watch.watchedAt.toEpochMilli(),
            )
        }
        return rows.chunked(IMPORT_BATCH).sumOf { batch -> dao.insertNew(batch).count { it != -1L } }
    }

    private suspend fun isPaused() = preferences.preferences.first().historyPaused

    private fun HistoryEntity.toSavedVideo() =
        SavedVideo(videoId, title, channelName, channelId, thumbnailUrl, durationSeconds)
}

/** YouTube-like resume rule: skip resuming in the first 10 s or the last 5 % (or 10 s) of a video. */
internal fun resumeFrom(positionMs: Long, durationSeconds: Long?): Long {
    if (positionMs < MIN_RESUME_MS) return 0
    val durationMs = (durationSeconds ?: return positionMs) * 1000
    if (durationMs <= 0) return positionMs
    val tail = maxOf(durationMs / 20, MIN_RESUME_MS)
    return if (positionMs >= durationMs - tail) 0 else positionMs
}

private const val MIN_RESUME_MS = 10_000L

/** Keeps each insert's SQL statement well under SQLite's variable limit. */
private const val IMPORT_BATCH = 500
