package com.utube.core.data.repository

import com.utube.core.data.model.HistoryEntry
import com.utube.core.data.model.SavedVideo
import com.utube.core.data.model.Subscription
import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.VideoExtractor
import com.utube.core.extractor.model.FeedKind
import com.utube.core.extractor.model.PageToken
import com.utube.core.extractor.model.ResolvedVideo
import com.utube.core.extractor.model.SearchFilter
import com.utube.core.extractor.model.SearchPage
import com.utube.core.extractor.model.VideoPage
import com.utube.core.extractor.model.VideoSummary
import com.utube.core.testing.FakeAccountRepository
import com.utube.core.testing.FakeFeedMemoryRepository
import com.utube.core.testing.FakeHistoryRepository
import com.utube.core.testing.FakeSubscriptionRepository
import com.utube.core.testing.nextPageToken
import com.utube.core.testing.testProfile
import com.utube.core.testing.testVideoSummary
import java.time.Instant
import kotlin.random.Random
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class DefaultShortsRepositoryTest {

    private val history = FakeHistoryRepository()
    private val subscriptions = FakeSubscriptionRepository()
    private val extractor = ShortsExtractor()
    private val memory = FakeFeedMemoryRepository()
    private val accounts = FakeAccountRepository()
    private val repository = DefaultShortsRepository(accounts, subscriptions, history, extractor, memory).apply {
        random = Random(1)
    }

    private fun short(id: String) = testVideoSummary(id).copy(isShort = true)

    @Test
    fun interleave_takesOneFromEachInTurn() {
        assertEquals(listOf(1, 3, 2, 4, 5), DefaultShortsRepository.interleave(listOf(listOf(1, 2), listOf(3, 4, 5))))
    }

    @Test
    fun feed_mixesSubscribedAndWatchedChannels_withoutWatchedShorts() = runTest {
        subscriptions.subscriptions.value = listOf(Subscription("UCsub", "Sub", null, Instant.EPOCH))
        history.entries.value = listOf(HistoryEntry(SavedVideo("w1", "w1", "Fav", "UCfav", null, null), Instant.EPOCH, 0))
        extractor.shorts["UCsub"] = listOf(short("a1"), short("a2"))
        extractor.shorts["UCfav"] = listOf(short("b1"), short("w1"))

        assertEquals(setOf("a1", "a2", "b1"), repository.feed().map { it.id }.toSet())
        assertEquals(setOf("UCsub", "UCfav"), extractor.calls.toSet())
    }

    @Test(expected = ExtractorException.Network::class)
    fun feed_throwsWhenEveryChannelFails() = runTest {
        subscriptions.subscriptions.value = listOf(Subscription("UCsub", "Sub", null, Instant.EPOCH))
        extractor.failure = ExtractorException.Network("offline")

        repository.feed()
    }

    @Test
    fun more_asksOtherChannels_andSkipsListedAndShownShorts() = runTest {
        subscriptions.subscriptions.value = (1..8).map { Subscription("UC$it", "Sub $it", null, Instant.EPOCH) }
        (1..8).forEach { extractor.shorts["UC$it"] = listOf(short("s$it"), short("t$it")) }
        val first = repository.feed().map { it.id }
        memory.markShown(listOf("t1", "t2", "t3", "t4", "t5", "t6", "t7", "t8"))

        val more = repository.more(first).map { it.id }

        assertEquals("four channels, then the other four", 8, extractor.calls.distinct().size)
        assertEquals("the s-Shorts of the other four", 4, more.size)
        assertEquals(emptySet<String>(), more.toSet() intersect first.toSet())
    }

    @Test
    fun withoutChannelsOrHistory_youTubesSequenceFillsTheFeed_andGoesOn() = runTest {
        extractor.sequence += VideoPage(listOf(short("q1"), short("q2")), nextPageToken())
        extractor.sequence += VideoPage(listOf(short("q2"), short("q3")), null)

        assertEquals(listOf("q1", "q2"), repository.feed().map { it.id })
        assertEquals("the next page, without repeats", listOf("q3"), repository.more(listOf("q1", "q2")).map { it.id })
        assertEquals(listOf<String?>(null), extractor.seeds)
    }

    @Test
    fun signedIn_theAccountsOwnShortsComeAlong_andGoOn() = runTest {
        accounts.activate(testProfile())
        accounts.shortsPages += VideoPage(listOf(short("p1")), nextPageToken())
        accounts.shortsPages += VideoPage(listOf(short("p2")), null)
        accounts.feedPages += VideoPage(emptyList(), null)

        val first = repository.feed().map { it.id }
        assertEquals(listOf("p1"), first)
        assertEquals(listOf("p2"), repository.more(first).map { it.id })
    }

    @Test
    fun sequencesStartFromWhatWasWatchedLately() = runTest {
        history.entries.value = listOf(HistoryEntry(SavedVideo("w1", "w1", null, null, null, 30), Instant.EPOCH, 0))

        repository.feed()

        assertEquals(setOf("w1", null), extractor.seeds.toSet())
    }

    private class ShortsExtractor : VideoExtractor {
        val shorts = mutableMapOf<String, List<VideoSummary>>()
        val calls = mutableListOf<String>()
        var failure: Exception? = null

        override suspend fun channelShorts(channelId: String): List<VideoSummary> {
            calls += channelId
            failure?.let { throw it }
            return shorts[channelId].orEmpty()
        }

        override suspend fun channelFeed(channelId: String): List<VideoSummary> = throw NotImplementedError()
        override suspend fun getVideo(videoId: String): ResolvedVideo = throw NotImplementedError()
        val sequence = ArrayDeque<VideoPage>()
        val seeds = mutableListOf<String?>()

        override suspend fun shortsFeed(seedVideoId: String?): VideoPage {
            seeds += seedVideoId
            failure?.let { throw it }
            return sequence.removeFirstOrNull() ?: VideoPage(emptyList(), null)
        }

        override suspend fun shortsFeedMore(page: PageToken) = sequence.removeFirstOrNull() ?: VideoPage(emptyList(), null)

        override suspend fun search(query: String, filter: SearchFilter): SearchPage = throw NotImplementedError()
        override suspend fun searchMore(page: PageToken): SearchPage = throw NotImplementedError()
        override suspend fun searchSuggestions(query: String): List<String> = throw NotImplementedError()
        override suspend fun feed(kind: FeedKind): VideoPage = throw NotImplementedError()
        override suspend fun feedMore(page: PageToken): VideoPage = throw NotImplementedError()
        override suspend fun getChannel(channelId: String) = throw NotImplementedError()
        override suspend fun channelVideosMore(page: PageToken): VideoPage = throw NotImplementedError()
        override suspend fun getPlaylist(playlistId: String) = throw NotImplementedError()
        override suspend fun playlistMore(page: PageToken): VideoPage = throw NotImplementedError()
    }
}
