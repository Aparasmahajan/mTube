package com.utube.core.data.repository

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

/** The Shorts tab's feed: Shorts from subscribed and often-watched channels, mixed. */
interface ShortsRepository {
    suspend fun feed(refresh: Boolean = false): List<VideoSummary>
}

@Singleton
internal class DefaultShortsRepository @Inject constructor(
    private val accounts: AccountRepository,
    private val subscriptions: SubscriptionRepository,
    private val history: HistoryRepository,
    private val extractor: VideoExtractor,
) : ShortsRepository {

    internal var clock: () -> Instant = Instant::now
    internal var random: Random = Random.Default

    private val lock = Mutex()
    private var cached: Pair<Instant, List<VideoSummary>>? = null

    override suspend fun feed(refresh: Boolean): List<VideoSummary> = lock.withLock {
        val now = clock()
        cached?.let { (at, shorts) -> if (!refresh && Duration.between(at, now) < CACHE_FOR) return shorts }
        compute().also { cached = now to it }
    }

    private suspend fun compute(): List<VideoSummary> {
        val watchedEntries = history.history(WATCHED_LIMIT).first()
        val watched = watchedEntries.mapTo(mutableSetOf()) { it.video.videoId }
        val subscribed = subscriptions.subscriptions.first().map { it.channelId }
        val subscribedSet = subscribed.toSet()
        val often = watchedEntries.mapNotNull { it.video.channelId }
            .filter { it !in subscribedSet }
            .groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }
            .take(WATCHED_CHANNELS)
            .map { it.key }
        val channels = (subscribed.shuffled(random).take(SUBSCRIBED_CHANNELS) + often).distinct()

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

        val sources = coroutineScope {
            val personal = async {
                if (accounts.state.first().active == null) emptyList()
                else attempt { accounts.personalFeed().items.filter { it.isShort } }
            }
            val perChannel = channels.map { id -> async { attempt { extractor.channelShorts(id).take(PER_CHANNEL) } } }
            listOf(personal.await()) + perChannel.awaitAll()
        }
        val result = interleave(sources)
            .distinctBy { it.id }
            .filter { it.id !in watched }
            .take(RESULT_LIMIT)
        if (result.isEmpty()) firstError?.let { throw it }
        return result
    }

    internal companion object {
        val CACHE_FOR: Duration = Duration.ofMinutes(30)
        const val WATCHED_LIMIT = 500
        const val SUBSCRIBED_CHANNELS = 6
        const val WATCHED_CHANNELS = 4
        const val PER_CHANNEL = 10
        const val PARALLEL_REQUESTS = 4
        const val RESULT_LIMIT = 60

        /** One from each source in turn, so no single channel fills the start of the feed. */
        fun <T> interleave(sources: List<List<T>>): List<T> = buildList {
            val longest = sources.maxOfOrNull { it.size } ?: 0
            for (i in 0 until longest) sources.forEach { source -> source.getOrNull(i)?.let(::add) }
        }
    }
}
