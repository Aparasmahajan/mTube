package com.utube.core.data.repository

import com.utube.core.data.recommend.Candidate
import com.utube.core.data.recommend.ForYouRanker
import com.utube.core.extractor.VideoExtractor
import com.utube.core.extractor.model.VideoSummary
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
        compute(now).also { cached = now to it }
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
    }
}
