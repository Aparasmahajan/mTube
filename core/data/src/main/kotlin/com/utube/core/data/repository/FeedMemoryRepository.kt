package com.utube.core.data.repository

import com.utube.core.data.db.FeedMemoryDao
import com.utube.core.data.db.HiddenEntity
import com.utube.core.data.db.ImpressionEntity
import com.utube.core.extractor.model.VideoSummary
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * What the feeds have already put on screen, and what the user asked not to see. Without it, Home
 * and Shorts offer the same top picks every time: watching a video removes it, but scrolling past
 * one didn't. Kept on the device only, for two weeks.
 */
interface FeedMemoryRepository {
    /** Videos and channels the user turned down. */
    val hidden: Flow<HiddenItems>

    /** These videos were on screen in a feed. */
    suspend fun markShown(videoIds: Collection<String>)

    suspend fun snapshot(): FeedMemory

    /** "Not interested". */
    suspend fun hideVideo(videoId: String)

    /** "Don't recommend channel". */
    suspend fun hideChannel(channelId: String)

    /** Forgets everything here, for a fresh start. */
    suspend fun reset()
}

data class HiddenItems(val videos: Set<String> = emptySet(), val channels: Set<String> = emptySet()) {
    fun allows(video: VideoSummary): Boolean = video.id !in videos && (video.channelId == null || video.channelId !in channels)
}

/** The memory at one moment. [shownAt] holds only videos shown recently enough to matter. */
data class FeedMemory(val shownAt: Map<String, Instant> = emptyMap(), val hidden: HiddenItems = HiddenItems()) {

    fun wasShown(videoId: String): Boolean = videoId in shownAt

    /**
     * [videos] without the hidden and the recently shown ones, in the same order. When fewer than
     * [minimum] are left, the ones shown longest ago fill up the end, so a feed never runs dry.
     */
    fun freshFirst(videos: List<VideoSummary>, minimum: Int): List<VideoSummary> {
        val (shown, fresh) = videos.filter(hidden::allows).partition { wasShown(it.id) }
        if (fresh.size >= minimum) return fresh
        return fresh + shown.sortedBy { shownAt[it.id] }.take(minimum - fresh.size)
    }
}

@Singleton
internal class DefaultFeedMemoryRepository @Inject constructor(
    private val dao: FeedMemoryDao,
) : FeedMemoryRepository {

    internal var clock: () -> Instant = Instant::now

    private val lock = Mutex()
    private var pruned = false

    override val hidden: Flow<HiddenItems> = dao.observeHidden().map { rows ->
        val (channels, videos) = rows.partition { it.isChannel }
        HiddenItems(videos.mapTo(mutableSetOf()) { it.id }, channels.mapTo(mutableSetOf()) { it.id })
    }

    override suspend fun markShown(videoIds: Collection<String>) {
        if (videoIds.isEmpty()) return
        lock.withLock {
            val now = clock().toEpochMilli()
            videoIds.distinct().chunked(BATCH).forEach { ids ->
                val counts = dao.impressions(ids).associate { it.videoId to it.shownCount }
                dao.upsert(ids.map { ImpressionEntity(it, (counts[it] ?: 0) + 1, now) })
            }
            if (!pruned) {
                dao.deleteBefore(now - KEEP.toMillis())
                pruned = true
            }
        }
    }

    override suspend fun snapshot(): FeedMemory = FeedMemory(
        shownAt = dao.shownSince(clock().minus(COOLDOWN).toEpochMilli()).associate { it.videoId to Instant.ofEpochMilli(it.shownAt) },
        hidden = hidden.first(),
    )

    override suspend fun hideVideo(videoId: String) = dao.hide(HiddenEntity(videoId, isChannel = false, clock().toEpochMilli()))

    override suspend fun hideChannel(channelId: String) = dao.hide(HiddenEntity(channelId, isChannel = true, clock().toEpochMilli()))

    override suspend fun reset() {
        dao.clearImpressions()
        dao.clearHidden()
    }

    private companion object {
        /** How long a video that was shown stays out of the feeds. */
        val COOLDOWN: Duration = Duration.ofDays(7)
        val KEEP: Duration = Duration.ofDays(14)
        const val BATCH = 200
    }
}
