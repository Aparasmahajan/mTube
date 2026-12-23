package com.utube.core.data.repository

import com.utube.core.data.db.FeedEntity
import com.utube.core.data.db.SubscriptionDao
import com.utube.core.data.db.SubscriptionEntity
import com.utube.core.data.model.Subscription
import com.utube.core.extractor.VideoExtractor
import com.utube.core.extractor.model.Thumbnail
import com.utube.core.extractor.model.VideoSummary
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

/** A channel to subscribe to, from a watch page, channel page or an import file. */
data class ChannelToFollow(val channelId: String, val name: String, val avatarUrl: String? = null)

data class FeedRefreshResult(val channels: Int, val failed: Int)

/**
 * Subscriptions kept on the device, with no account. The feed is assembled from each channel's
 * public RSS feed (one small request per channel), the way NewPipe does it.
 */
interface SubscriptionRepository {
    val subscriptions: Flow<List<Subscription>>

    /** Newest uploads across all subscriptions. */
    val feed: Flow<List<VideoSummary>>

    fun isSubscribed(channelId: String): Flow<Boolean>

    suspend fun subscribe(channel: ChannelToFollow)

    suspend fun unsubscribe(channelId: String)

    /** Adds many subscriptions at once (import); returns how many were new. */
    suspend fun import(channels: List<ChannelToFollow>): Int

    /** Fetches every subscription's latest uploads. Failures of single channels are counted, not thrown. */
    suspend fun refreshFeed(): FeedRefreshResult
}

@Singleton
internal class DefaultSubscriptionRepository @Inject constructor(
    private val dao: SubscriptionDao,
    private val extractor: VideoExtractor,
) : SubscriptionRepository {

    private val refreshLock = Mutex()

    override val subscriptions: Flow<List<Subscription>> = dao.observeAll().map { list ->
        list.map { Subscription(it.channelId, it.name, it.avatarUrl, Instant.ofEpochMilli(it.subscribedAt)) }
    }

    override val feed: Flow<List<VideoSummary>> = dao.observeFeed(FEED_LIMIT).map { list -> list.map { it.toSummary() } }

    override fun isSubscribed(channelId: String): Flow<Boolean> = dao.observeIsSubscribed(channelId)

    override suspend fun subscribe(channel: ChannelToFollow) {
        dao.upsert(listOf(channel.toEntity(System.currentTimeMillis())))
        // Fill the feed for this channel right away; a failure just waits for the next refresh.
        runCatching { fetchChannel(channel.channelId) }.onFailure { if (it is CancellationException) throw it }
    }

    override suspend fun unsubscribe(channelId: String) {
        dao.delete(channelId)
        dao.deleteFeedOf(channelId)
    }

    override suspend fun import(channels: List<ChannelToFollow>): Int {
        val existing = dao.all().mapTo(mutableSetOf()) { it.channelId }
        val now = System.currentTimeMillis()
        val new = channels.distinctBy { it.channelId }.filter { it.channelId !in existing }
        dao.upsert(new.mapIndexed { index, channel -> channel.toEntity(now + index) })
        return new.size
    }

    override suspend fun refreshFeed(): FeedRefreshResult = refreshLock.withLock {
        val channels = dao.all()
        val permits = Semaphore(PARALLEL_REQUESTS)
        val failures = coroutineScope {
            channels.map { channel ->
                async {
                    permits.withPermit {
                        try {
                            fetchChannel(channel.channelId)
                            0
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            1
                        }
                    }
                }
            }.awaitAll().sum()
        }
        dao.deleteFeedBefore(System.currentTimeMillis() - FEED_MAX_AGE.toMillis())
        FeedRefreshResult(channels.size, failures)
    }

    private suspend fun fetchChannel(channelId: String) {
        val videos = extractor.channelFeed(channelId)
        dao.upsertFeed(
            videos.mapNotNull { video ->
                val uploaded = video.uploadDate ?: return@mapNotNull null
                FeedEntity(
                    videoId = video.id,
                    channelId = channelId,
                    channelName = video.channelName,
                    title = video.title,
                    thumbnailUrl = video.thumbnails.bestUrl(),
                    uploadedAt = uploaded.toEpochMilli(),
                    viewCount = video.viewCount,
                    isShort = video.isShort,
                )
            },
        )
    }

    private fun ChannelToFollow.toEntity(at: Long) = SubscriptionEntity(channelId, name, avatarUrl, at)

    private fun FeedEntity.toSummary() = VideoSummary(
        id = videoId,
        title = title,
        channelName = channelName,
        channelId = channelId,
        thumbnails = listOfNotNull(thumbnailUrl).map { Thumbnail(it, 0, 0) },
        durationSeconds = null,
        viewCount = viewCount,
        uploadedText = null,
        isShort = isShort,
        isLive = false,
        isChannelVerified = false,
        uploadDate = Instant.ofEpochMilli(uploadedAt),
    )

    private companion object {
        const val FEED_LIMIT = 500
        const val PARALLEL_REQUESTS = 6
        val FEED_MAX_AGE: Duration = Duration.ofDays(90)
    }
}

/** Largest thumbnail up to a phone-sized width, to keep stored URLs light. */
internal fun List<Thumbnail>.bestUrl(): String? =
    filter { it.width in 1..800 }.maxByOrNull { it.width }?.url ?: maxByOrNull { it.width }?.url
