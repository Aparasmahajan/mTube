package com.utube.core.data.repository

import com.utube.core.extractor.VideoExtractor
import com.utube.core.extractor.model.PageToken
import com.utube.core.extractor.model.VideoLink
import com.utube.core.extractor.model.VideoPage
import com.utube.core.extractor.model.VideoSummary
import java.time.Duration
import java.time.Instant
import java.util.Collections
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
 * The Shorts feed: YouTube's own sequence, started from what was watched lately, mixed with Shorts
 * from the account, from subscribed and often-watched channels, and from searches around them.
 */
interface ShortsRepository {
    suspend fun feed(refresh: Boolean = false): List<VideoSummary>

    /** More Shorts after [listed], for endless swiping. Empty when nothing new was found. */
    suspend fun more(listed: List<String>): List<VideoSummary>

    /** The full video a Short belongs to, when its creator linked one. */
    suspend fun fullVideoOf(shortId: String): VideoLink?
}

@Singleton
internal class DefaultShortsRepository @Inject constructor(
    private val accounts: AccountRepository,
    private val subscriptions: SubscriptionRepository,
    private val history: HistoryRepository,
    private val extractor: VideoExtractor,
    private val memory: FeedMemoryRepository,
) : ShortsRepository {

    internal var clock: () -> Instant = Instant::now
    internal var random: Random = Random.Default

    private val lock = Mutex()
    private var cached: Pair<Instant, List<VideoSummary>>? = null

    /** Channels whose Shorts were fetched already, so each round asks others. */
    private val usedChannels = mutableSetOf<String>()
    private val usedQueries = mutableSetOf<String>()

    /** Where the account's home feed goes on; null at the start and at the end. */
    private var personalNext: PageToken? = null

    /** The same for the account's own Shorts feed. */
    private var personalShortsNext: PageToken? = null

    /** Where YouTube's Shorts sequences go on, one per seed. */
    private var sequences: List<PageToken> = emptyList()

    override suspend fun feed(refresh: Boolean): List<VideoSummary> = lock.withLock {
        val now = clock()
        cached?.let { (at, shorts) ->
            if (!refresh && Duration.between(at, now) < CACHE_FOR) {
                val seen = memory.snapshot()
                val left = shorts.filter { !seen.wasShown(it.id) && seen.hidden.allows(it) }
                if (left.size == shorts.size || left.size >= MIN_RESULTS) return left
            }
        }
        personalNext = null
        personalShortsNext = null
        compute(emptySet(), isFirstPage = true).also { cached = now to it }
    }

    override suspend fun more(listed: List<String>): List<VideoSummary> = lock.withLock {
        compute(listed.toSet(), isFirstPage = false)
    }

    override suspend fun fullVideoOf(shortId: String): VideoLink? = extractor.fullVideoOf(shortId)

    private suspend fun compute(listed: Set<String>, isFirstPage: Boolean): List<VideoSummary> {
        val watchedEntries = history.history(WATCHED_LIMIT).first()
        val watched = watchedEntries.mapTo(mutableSetOf()) { it.video.videoId }
        val subscribed = subscriptions.subscriptions.first()
        val subscribedSet = subscribed.mapTo(mutableSetOf()) { it.channelId }
        val often = watchedEntries.mapNotNull { it.video.channelId }
            .filter { it !in subscribedSet }
            .groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }
            .map { it.key }
        // Once every channel had its turn, start over (their newest may have changed).
        if (isFirstPage && (subscribedSet + often).all { it in usedChannels }) usedChannels.clear()
        val channels = subscribedSet.filter { it !in usedChannels }.shuffled(random).take(SUBSCRIBED_CHANNELS) +
            often.filter { it !in usedChannels }.take(WATCHED_CHANNELS)
        usedChannels += channels

        var firstError: Exception? = null
        val permits = Semaphore(PARALLEL_REQUESTS)
        suspend fun attempt(block: suspend () -> List<VideoSummary>): List<VideoSummary> = permits.withPermit {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (firstError == null) firstError = e
                emptyList()
            }
        }

        val topics = (subscribed.map { it.name } + watchedEntries.mapNotNull { it.video.channelName }).distinct()
        if (isFirstPage && topics.all { it in usedQueries }) usedQueries.clear()
        val queries = topics.filter { it !in usedQueries }.shuffled(random).take(SEARCHES)
        usedQueries += queries
        // Prefer what looks like a Short: its sequence stays closer to the taste for Shorts.
        val seeds = watchedEntries.take(SEED_POOL)
            .sortedBy { if ((it.video.durationSeconds ?: Long.MAX_VALUE) <= SHORT_MAX_SECONDS) 0 else 1 }
            .take(SEED_POOL / 2)
            .shuffled(random)
            .take(SEEDS)
            .map { it.video.videoId }

        val nextSequences = Collections.synchronizedList(mutableListOf<PageToken>())
        suspend fun sequence(fetch: suspend () -> VideoPage) = attempt { fetch().also { page -> page.nextPage?.let(nextSequences::add) }.items }

        val sources = coroutineScope {
            val signedIn = accounts.state.first().active != null
            val own = async { if (signedIn) attempt { ownSequence(isFirstPage) } else emptyList() }
            val personal = async { if (signedIn) attempt { personalShorts(isFirstPage) } else emptyList() }
            val going = if (isFirstPage) emptyList() else sequences
            val sequenced = if (going.isNotEmpty()) {
                going.map { token -> async { sequence { extractor.shortsFeedMore(token) } } }
            } else {
                // The last one without a seed, for something outside the usual.
                (seeds + null).map { seed -> async { sequence { extractor.shortsFeed(seed) } } }
            }
            val perChannel = channels.map { id -> async { attempt { extractor.channelShorts(id).take(PER_CHANNEL) } } }
            val found = queries.map { query -> async { attempt { extractor.searchShorts(query).take(PER_CHANNEL) } } }
            listOf(own.await(), personal.await()) + sequenced.awaitAll() + perChannel.awaitAll() + found.awaitAll()
        }
        sequences = nextSequences.toList()
        val candidates = interleave(sources)
            .distinctBy { it.id }
            .filter { it.id !in watched && it.id !in listed }
        // The first page may fall back on Shorts from before; further pages bring only new ones.
        val result = memory.snapshot().freshFirst(candidates, if (isFirstPage) MIN_RESULTS else 0).take(RESULT_LIMIT)
        if (result.isEmpty()) firstError?.let { throw it }
        return result
    }

    /** The account's own Shorts feed, as YouTube would play it. */
    private suspend fun ownSequence(isFirstPage: Boolean): List<VideoSummary> {
        val page = if (isFirstPage) accounts.personalShorts() else accounts.personalShorts(personalShortsNext ?: return emptyList())
        personalShortsNext = page.nextPage
        return page.items
    }

    /** The Shorts YouTube puts on the account's home feed. */
    private suspend fun personalShorts(isFirstPage: Boolean): List<VideoSummary> {
        val page = if (isFirstPage) accounts.personalFeed() else accounts.personalFeedMore(personalNext ?: return emptyList())
        personalNext = page.nextPage
        return page.items.filter { it.isShort }
    }

    internal companion object {
        val CACHE_FOR: Duration = Duration.ofMinutes(30)
        const val WATCHED_LIMIT = 500
        const val SUBSCRIBED_CHANNELS = 4
        const val WATCHED_CHANNELS = 2
        const val PER_CHANNEL = 10
        const val PARALLEL_REQUESTS = 4
        const val RESULT_LIMIT = 60
        const val MIN_RESULTS = 10
        const val SEARCHES = 1
        const val SEEDS = 2
        const val SEED_POOL = 20
        const val SHORT_MAX_SECONDS = 180L

        /** One from each source in turn, so no single channel fills the start of the feed. */
        fun <T> interleave(sources: List<List<T>>): List<T> = buildList {
            val longest = sources.maxOfOrNull { it.size } ?: 0
            for (i in 0 until longest) sources.forEach { source -> source.getOrNull(i)?.let(::add) }
        }
    }
}
