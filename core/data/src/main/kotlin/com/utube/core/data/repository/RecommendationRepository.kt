package com.utube.core.data.repository

import com.utube.core.data.recommend.Candidate
import com.utube.core.data.recommend.ForYouRanker
import com.utube.core.extractor.ExtractorException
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

    /**
     * More videos below [listed], for endless scrolling. Empty when there's nothing more to find.
     * They come from history not used yet, then from what was just recommended: the mix of a
     * recommended video leads one step further away from what the user already knows.
     */
    suspend fun forYouMore(listed: List<String>): List<VideoSummary>
}

@Singleton
internal class DefaultRecommendationRepository @Inject constructor(
    private val history: HistoryRepository,
    private val subscriptions: SubscriptionRepository,
    private val extractor: VideoExtractor,
    private val memory: FeedMemoryRepository,
) : RecommendationRepository {

    internal var clock: () -> Instant = Instant::now
    internal var random: Random = Random.Default

    private val lock = Mutex()
    private var cached: Pair<Instant, List<VideoSummary>>? = null

    /** Videos whose mixes were used already, so each refresh and page starts from others. */
    private val usedSeeds = mutableSetOf<String>()

    override suspend fun forYou(refresh: Boolean): List<VideoSummary> = lock.withLock {
        val now = clock()
        val seen = memory.snapshot()
        cached?.let { (at, videos) ->
            if (!refresh && Duration.between(at, now) < CACHE_FOR) {
                // Reopened soon after: go on with what wasn't on screen yet, while there's enough.
                val left = videos.filter { !seen.wasShown(it.id) && seen.hidden.allows(it) }
                if (left.size == videos.size || left.size >= MIN_RESULTS) return left
            }
        }
        val subscribed = subscriptions.subscriptions.first()
        withAvatars(compute(now, seen), subscribed).also { cached = now to it }
    }

    override suspend fun forYouMore(listed: List<String>): List<VideoSummary> = lock.withLock {
        val now = clock()
        val seen = memory.snapshot()
        val watched = history.history(WATCHED_LIMIT).first()
        val recent = watched.take(SIGNAL_LIMIT)
        val requests = Requests()

        val fromHistory = ForYouRanker.pickSeeds(recent.filter { it.video.videoId !in usedSeeds }, now, random, MORE_HISTORY_SEEDS)
            .map { (entry, weight) -> Seed(entry.video.videoId, weight) }
        val fromFeed = listed.filter { it !in usedSeeds }.shuffled(random)
            .take(MORE_SEEDS - fromHistory.size)
            .map { Seed(it, EXPLORE_WEIGHT) }
        val seeds = fromHistory + fromFeed
        if (seeds.isEmpty()) return emptyList()

        val exclude = watched.mapTo(mutableSetOf()) { it.video.videoId } + listed
        val candidates = mixes(seeds, requests)
        val fresh = candidates.filter { it.video.id !in exclude && !seen.wasShown(it.video.id) && seen.hidden.allows(it.video) }
        // Only a failure is worth reporting; finding nothing new just ends the feed.
        if (candidates.isEmpty()) requests.firstError?.let { throw it }
        val videos = ForYouRanker.rank(fresh, emptySet(), ForYouRanker.channelAffinity(recent, now), MORE_LIMIT)
        withAvatars(videos, subscriptions.subscriptions.first())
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

    private suspend fun compute(now: Instant, seen: FeedMemory): List<VideoSummary> {
        val watchedEntries = history.history(WATCHED_LIMIT).first()
        val recent = watchedEntries.take(SIGNAL_LIMIT)
        val uploads = subscriptions.feed.first().filter { video ->
            if (video.isShort) return@filter false
            val uploaded = video.uploadDate ?: return@filter true
            Duration.between(uploaded, now) < SUBSCRIPTION_WINDOW
        }
        val subscribed = subscriptions.subscriptions.first().mapTo(mutableSetOf()) { it.channelId }
        val watched = watchedEntries.mapTo(mutableSetOf()) { it.video.videoId }

        if (recent.isEmpty()) {
            return seen.freshFirst(uploads.filter { it.id !in watched }, MIN_RESULTS).take(ForYouRanker.RESULT_LIMIT)
        }

        // Seeds not used since the app started, so a refresh explores another part of the history.
        val unused = recent.filter { it.video.videoId !in usedSeeds }
        if (unused.isEmpty()) usedSeeds.clear()
        val seeds = ForYouRanker.pickSeeds(unused.ifEmpty { recent }, now, random)
            .map { (entry, weight) -> Seed(entry.video.videoId, weight) }
        val affinity = ForYouRanker.channelAffinity(recent, now)
        val affinityChannels = affinity.entries
            .filter { it.key !in subscribed }
            .sortedByDescending { it.value }
            .take(ForYouRanker.AFFINITY_CHANNELS)

        val requests = Requests()
        val candidates: List<Candidate> = coroutineScope {
            val mixes = async { mixes(seeds, requests) }
            val channels = affinityChannels.map { (channelId, score) ->
                async {
                    requests.attempt { extractor.channelFeed(channelId) }
                        ?.filter { video -> !video.isShort && (video.uploadDate?.let { Duration.between(it, now) < CHANNEL_WINDOW } ?: true) }
                        ?.let { ForYouRanker.fromChannel(score, it, now) }
                        .orEmpty()
                }
            }
            mixes.await() + channels.awaitAll().flatten() + ForYouRanker.fromSubscriptions(uploads, now)
        }

        // Every remote source failed and there's nothing local: report it instead of an empty feed.
        if (candidates.isEmpty()) requests.firstError?.let { throw it }

        val exclude = watched + seeds.map { it.videoId }
        fun Candidate.isNew() = video.id !in exclude && !seen.wasShown(video.id) && seen.hidden.allows(video)
        var fresh = candidates.filter { it.isNew() }

        // Most of it was on screen before: look one step further, in the mixes of these videos.
        val repeats = candidates.filter { seen.wasShown(it.video.id) && it.video.id !in exclude }
        if (repeats.isNotEmpty() && fresh.distinctBy { it.video.id }.size < ENOUGH_RESULTS) {
            val further = (fresh + repeats).map { it.video.id }.distinct()
                .filter { it !in usedSeeds }
                .shuffled(random)
                .take(MORE_SEEDS)
                .map { Seed(it, EXPLORE_WEIGHT) }
            fresh = fresh + mixes(further, requests).filter { it.isNew() }
        }

        val ranked = ForYouRanker.rank(fresh, emptySet(), affinity)
        if (ranked.size >= MIN_RESULTS) return ranked
        // Still little that's new: fill up with what was shown longest ago.
        return seen.freshFirst(ranked + ForYouRanker.rank(repeats, emptySet(), affinity), MIN_RESULTS)
    }

    private suspend fun mixes(seeds: List<Seed>, requests: Requests): List<Candidate> = coroutineScope {
        usedSeeds += seeds.map { it.videoId }
        seeds.map { seed ->
            async {
                requests.attempt { extractor.mix(seed.videoId) }
                    // Shorts have their own shelf and tab.
                    ?.filterNot { it.isShort }
                    ?.let { ForYouRanker.fromMix(seed.videoId, seed.weight, it) }
                    .orEmpty()
            }
        }.awaitAll().flatten()
    }

    private data class Seed(val videoId: String, val weight: Double)

    /** A few requests at a time; failures leave a gap rather than failing the feed. */
    private class Requests {
        private val permits = Semaphore(PARALLEL_REQUESTS)

        @Volatile
        var firstError: Exception? = null
            private set

        suspend fun <T> attempt(block: suspend () -> T): T? = permits.withPermit {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: ExtractorException.ContentUnavailable) {
                // Some videos simply have no mix. That's nothing to report, and trying again won't help.
                null
            } catch (e: Exception) {
                if (firstError == null) firstError = e
                null
            }
        }
    }

    private companion object {
        val CACHE_FOR: Duration = Duration.ofMinutes(30)
        val SUBSCRIPTION_WINDOW: Duration = Duration.ofDays(14)
        val CHANNEL_WINDOW: Duration = Duration.ofDays(30)
        const val WATCHED_LIMIT = 2_000
        const val SIGNAL_LIMIT = 200
        const val PARALLEL_REQUESTS = 4

        /** Below this many new videos, older ones fill up the feed. */
        const val MIN_RESULTS = 15

        /** Below this many new videos, the feed looks further for more. */
        const val ENOUGH_RESULTS = 40
        const val MORE_SEEDS = 4
        const val MORE_HISTORY_SEEDS = 2
        const val MORE_LIMIT = 40

        /** What a recommended (not watched) video says about taste, next to a watched one's 0.5–1.5. */
        const val EXPLORE_WEIGHT = 0.4
        const val AVATAR_LOOKUP_WINDOW = 30
        const val AVATAR_LOOKUPS = 12
        const val AVATAR_LOOKUP_TIMEOUT_MS = 5_000L
    }
}
