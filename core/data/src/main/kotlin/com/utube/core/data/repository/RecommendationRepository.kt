package com.utube.core.data.repository

import com.utube.core.data.recommend.Candidate
import com.utube.core.data.recommend.ForYouRanker
import com.utube.core.extractor.VideoExtractor
import com.utube.core.data.model.Subscription
import com.utube.core.extractor.model.Thumbnail
import com.utube.core.extractor.model.VideoSummary
import java.util.concurrent.ConcurrentHashMap
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The account-free "For you" feed: recommendations computed on the device from watch history,
 * subscriptions and YouTube's public mixes. No account and no tracking; see [ForYouRanker] for
 * the ranking.
 */
interface RecommendationRepository {
    /**
     * Up to about 60 videos. Results are reused for a while; [refresh] computes new ones with
     * fresh seeds. Empty when there's nothing to go on yet (no history and no subscriptions).
     */
    suspend fun forYou(refresh: Boolean = false): List<VideoSummary>
}

@Singleton
internal class DefaultRecommendationRepository @Inject constructor(
    private val history: HistoryRepository,
    private val subscriptions: SubscriptionRepository,
    private val extractor: VideoExtractor,
) : RecommendationRepository {

    internal var clock: () -> Instant = Instant::now
    internal var random: Random = Random.Default

    private val lock = Mutex()
    private var cached: Pair<Instant, List<VideoSummary>>? = null

    override suspend fun forYou(refresh: Boolean): List<VideoSummary> = lock.withLock {
        val now = clock()
        cached?.let { (at, videos) -> if (!refresh && Duration.between(at, now) < CACHE_FOR) return videos }
        val subscribed = subscriptions.subscriptions.first()
        withAvatars(compute(now), subscribed).also { cached = now to it }
    }

    /** Channel id → avatars found by lookup (empty: the channel has none). Failures aren't kept. */
    private val avatarCache = ConcurrentHashMap<String, List<Thumbnail>>()

    /**
     * Mixes and RSS feeds don't carry channel avatars. Fill them from subscriptions, from other
     * results of the same channel, and by looking up the first few channels still missing one,
     * within a time limit so a slow lookup never holds the feed back.
     */
    private suspend fun withAvatars(videos: List<VideoSummary>, subscribed: List<Subscription>): List<VideoSummary> {
        fun known(): Map<String, List<Thumbnail>> = buildMap {
            putAll(avatarCache)
            videos.forEach { v -> v.channelId?.let { if (v.channelAvatars.isNotEmpty()) put(it, v.channelAvatars) } }
            subscribed.forEach { s -> s.avatarUrl?.let { put(s.channelId, listOf(Thumbnail(it, 0, 0))) } }
        }
        val before = known()
        val missing = videos.take(AVATAR_LOOKUP_WINDOW)
            .mapNotNull { v -> v.channelId?.takeIf { v.channelAvatars.isEmpty() && it !in before } }
            .distinct()
            .take(AVATAR_LOOKUPS)
        if (missing.isNotEmpty()) {
            val permits = Semaphore(PARALLEL_REQUESTS)
            withTimeoutOrNull(AVATAR_LOOKUP_TIMEOUT_MS) {
                coroutineScope {
                    missing.map { id ->
                        async {
                            permits.withPermit {
                                try {
                                    avatarCache[id] = extractor.channelAvatars(id)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    // Not cached: tried again on the next refresh.
                                }
                            }
                        }
                    }.awaitAll()
                }
            }
        }
        val avatars = if (missing.isEmpty()) before else known()
        return videos.map { v ->
            val found = v.channelId?.takeIf { v.channelAvatars.isEmpty() }?.let { avatars[it] }
            if (found.isNullOrEmpty()) v else v.copy(channelAvatars = found)
        }
    }

    private suspend fun compute(now: Instant): List<VideoSummary> {
        val watchedEntries = history.history(WATCHED_LIMIT).first()
        val recent = watchedEntries.take(SIGNAL_LIMIT)
        val uploads = subscriptions.feed.first().filter { video ->
            val uploaded = video.uploadDate ?: return@filter true
            Duration.between(uploaded, now) < SUBSCRIPTION_WINDOW
        }
        val subscribed = subscriptions.subscriptions.first().mapTo(mutableSetOf()) { it.channelId }
        val watched = watchedEntries.mapTo(mutableSetOf()) { it.video.videoId }

        if (recent.isEmpty()) return uploads.filter { it.id !in watched }.take(ForYouRanker.RESULT_LIMIT)

        val seeds = ForYouRanker.pickSeeds(recent, now, random)
        val affinity = ForYouRanker.channelAffinity(recent, now)
        val affinityChannels = affinity.entries
            .filter { it.key !in subscribed }
            .sortedByDescending { it.value }
            .take(ForYouRanker.AFFINITY_CHANNELS)

        val permits = Semaphore(PARALLEL_REQUESTS)
        var firstError: Exception? = null
        suspend fun <T> attempt(block: suspend () -> T): T? = permits.withPermit {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (firstError == null) firstError = e
                null
            }
        }

        val candidates: List<Candidate> = coroutineScope {
            val mixes = seeds.map { (entry, weight) ->
                async { attempt { extractor.mix(entry.video.videoId) }?.let { ForYouRanker.fromMix(entry.video.videoId, weight, it) }.orEmpty() }
            }
            val channels = affinityChannels.map { (channelId, score) ->
                async {
                    attempt { extractor.channelFeed(channelId) }
                        ?.filter { video -> video.uploadDate?.let { Duration.between(it, now) < CHANNEL_WINDOW } ?: true }
                        ?.let { ForYouRanker.fromChannel(score, it, now) }
                        .orEmpty()
                }
            }
            (mixes + channels).awaitAll().flatten() + ForYouRanker.fromSubscriptions(uploads, now)
        }

        // Every remote source failed and there's nothing local: report it instead of an empty feed.
        if (candidates.isEmpty()) firstError?.let { throw it }

        return ForYouRanker.rank(candidates, watched + seeds.map { it.first.video.videoId }, affinity)
    }

    private companion object {
        val CACHE_FOR: Duration = Duration.ofMinutes(30)
        val SUBSCRIPTION_WINDOW: Duration = Duration.ofDays(14)
        val CHANNEL_WINDOW: Duration = Duration.ofDays(30)
        const val WATCHED_LIMIT = 2_000
        const val SIGNAL_LIMIT = 200
        const val PARALLEL_REQUESTS = 4
        const val AVATAR_LOOKUP_WINDOW = 30
        const val AVATAR_LOOKUPS = 12
        const val AVATAR_LOOKUP_TIMEOUT_MS = 5_000L
    }
}
