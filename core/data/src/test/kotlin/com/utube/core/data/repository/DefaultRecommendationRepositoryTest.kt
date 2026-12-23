package com.utube.core.data.repository

import com.utube.core.data.model.HistoryEntry
import com.utube.core.data.model.SavedVideo
import com.utube.core.data.model.Subscription
import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.UnavailableReason
import com.utube.core.extractor.VideoExtractor
import com.utube.core.extractor.model.FeedKind
import com.utube.core.extractor.model.PageToken
import com.utube.core.extractor.model.ResolvedVideo
import com.utube.core.extractor.model.SearchFilter
import com.utube.core.extractor.model.SearchPage
import com.utube.core.extractor.model.Thumbnail
import com.utube.core.extractor.model.VideoPage
import com.utube.core.extractor.model.VideoSummary
import com.utube.core.testing.FakeFeedMemoryRepository
import com.utube.core.testing.FakeHistoryRepository
import com.utube.core.testing.FakeSubscriptionRepository
import com.utube.core.testing.testVideoSummary
import java.time.Duration
import java.time.Instant
import kotlin.random.Random
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultRecommendationRepositoryTest {

    private var now = Instant.parse("2026-12-03T12:00:00Z")
    private val history = FakeHistoryRepository()
    private val subscriptions = FakeSubscriptionRepository()
    private val extractor = MixExtractor()

    private val memory = FakeFeedMemoryRepository()

    private val repository = DefaultRecommendationRepository(history, subscriptions, extractor, memory).apply {
        clock = { now }
        random = Random(1)
    }

    private fun video(id: String, channel: String = "UC_$id") = testVideoSummary(id).copy(channelId = channel, channelName = channel)

    private fun watch(id: String, channel: String) {
        history.entries.value = history.entries.value +
            HistoryEntry(SavedVideo(id, id, channel, channel, null, null), now.minus(Duration.ofDays(1)), 0)
    }

    @Test
    fun noHistory_fallsBackToRecentSubscriptionUploads() = runTest {
        subscriptions.feed.value = listOf(
            video("fresh").copy(uploadDate = now.minus(Duration.ofDays(1))),
            video("stale").copy(uploadDate = now.minus(Duration.ofDays(30))),
        )

        assertEquals(listOf("fresh"), repository.forYou().map { it.id })
        assertTrue(extractor.mixCalls.isEmpty())
    }

    @Test
    fun history_buildsFromMixesAndOftenWatchedChannels() = runTest {
        watch("seed1", "UCfav")
        watch("seed2", "UCfav")
        extractor.mixes["seed1"] = listOf(video("seed1"), video("m1"), video("seed2"), video("shared"))
        extractor.mixes["seed2"] = listOf(video("seed2"), video("shared"), video("m2"))
        extractor.channelUploads["UCfav"] = listOf(video("upload", "UCfav").copy(uploadDate = now.minus(Duration.ofDays(2))))

        val ids = repository.forYou().map { it.id }

        assertEquals("in both mixes", "shared", ids.first())
        assertEquals(setOf("shared", "m1", "m2", "upload"), ids.toSet())
        assertEquals(setOf("seed1", "seed2"), extractor.mixCalls.toSet())
    }

    @Test
    fun subscribedChannels_areNotFetchedTwice() = runTest {
        watch("seed", "UCsub")
        subscriptions.subscriptions.value = listOf(Subscription("UCsub", "Sub", null, Instant.EPOCH))

        repository.forYou()

        assertTrue(extractor.channelCalls.isEmpty())
    }

    @Test
    fun resultsAreCachedUntilRefresh() = runTest {
        watch("seed", "UCx")
        extractor.mixes["seed"] = listOf(video("seed"), video("a"))

        repository.forYou()
        repository.forYou()
        assertEquals(1, extractor.mixCalls.size)

        repository.forYou(refresh = true)
        assertEquals(2, extractor.mixCalls.size)

        now = now.plus(Duration.ofHours(1))
        repository.forYou()
        assertEquals("cache expires", 3, extractor.mixCalls.size)
    }

    @Test
    fun everySourceFailing_reportsTheError() = runTest {
        watch("seed", "UCx")
        extractor.failure = ExtractorException.Network("offline")

        val error = runCatching { repository.forYou() }.exceptionOrNull()

        assertTrue(error is ExtractorException.Network)
    }

    @Test
    fun oneFailingMix_stillReturnsTheOthers() = runTest {
        watch("good", "UCx")
        watch("bad", "UCy")
        extractor.mixes["good"] = listOf(video("good"), video("ok"))
        extractor.failingMixes += "bad"

        assertTrue("ok" in repository.forYou().map { it.id })
    }

    @Test
    fun missingChannelAvatars_areFilledFromSubscriptionsAndLookups() = runTest {
        watch("seed", "UCseen")
        subscriptions.subscriptions.value = listOf(Subscription("UCsub", "Sub", "https://img/sub", Instant.EPOCH))
        extractor.mixes["seed"] = listOf(video("seed"), video("a", "UCsub"), video("b", "UCother"), video("c", "UCother"))
        extractor.avatars["UCother"] = listOf(Thumbnail("https://img/other", 88, 88))

        val byId = repository.forYou().associateBy { it.id }

        assertEquals("https://img/sub", byId.getValue("a").channelAvatars.single().url)
        assertEquals("https://img/other", byId.getValue("b").channelAvatars.single().url)
        assertEquals("https://img/other", byId.getValue("c").channelAvatars.single().url)
        assertEquals("one lookup per channel, none for subscriptions", listOf("UCother"), extractor.avatarCalls)

        repository.forYou(refresh = true)
        assertEquals("found avatars are remembered", listOf("UCother"), extractor.avatarCalls)
    }

    @Test
    fun videosAlreadyShown_areReplacedByNewOnes() = runTest {
        watch("seed", "UCx")
        extractor.mixes["seed"] = listOf(video("seed")) + (1..40).map { video("a$it") }
        val first = repository.forYou().map { it.id }
        val shown = first.take(10)
        memory.markShown(shown)

        val second = repository.forYou(refresh = true).map { it.id }

        assertTrue("nothing shown comes back", second.none { it in shown })
        assertEquals(30, second.size)
    }

    @Test
    fun reopeningWithinTheCacheTime_goesOnWithWhatWasNotShown() = runTest {
        watch("seed", "UCx")
        extractor.mixes["seed"] = listOf(video("seed")) + (1..40).map { video("a$it") }
        val first = repository.forYou().map { it.id }
        memory.markShown(first.take(8))

        assertEquals(first.drop(8), repository.forYou().map { it.id })
        assertEquals("no new request", 1, extractor.mixCalls.size)
    }

    @Test
    fun whenEverythingWasShown_looksFurtherInTheMixesOfThoseVideos() = runTest {
        watch("seed", "UCx")
        extractor.mixes["seed"] = listOf(video("seed"), video("a"))
        extractor.mixes["a"] = listOf(video("a"), video("further"))
        memory.markShown(listOf("a"))

        assertEquals("new first, the old one only fills up", listOf("further", "a"), repository.forYou().map { it.id })
    }

    @Test
    fun more_explores_withoutRepeatingTheListOrUsingASeedTwice() = runTest {
        watch("seed", "UCx")
        extractor.mixes["seed"] = listOf(video("seed"), video("a"), video("b"))
        extractor.mixes["a"] = listOf(video("a"), video("b"), video("c"))
        extractor.mixes["b"] = listOf(video("b"), video("d"), video("seed"))
        val listed = repository.forYou().map { it.id }

        val more = repository.forYouMore(listed).map { it.id }

        assertEquals(setOf("c", "d"), more.toSet())
        assertEquals("the seed's own mix isn't fetched again", 1, extractor.mixCalls.count { it == "seed" })
    }

    @Test
    fun shortsOfChannels_stayOut() = runTest {
        watch("seed", "UCfav")
        subscriptions.feed.value = listOf(video("subShort").copy(isShort = true), video("subVideo"))
        extractor.channelUploads["UCfav"] = listOf(video("short", "UCfav").copy(isShort = true), video("upload", "UCfav"))

        assertEquals(setOf("subVideo", "upload"), repository.forYou().map { it.id }.toSet())
    }

    @Test
    fun videosWithoutAMix_endTheFeedQuietly() = runTest {
        watch("seed", "UCx")
        extractor.failure = ExtractorException.ContentUnavailable(UnavailableReason.OTHER, "no mix")

        assertTrue(repository.forYou().isEmpty())
        assertTrue(repository.forYouMore(listOf("a", "b")).isEmpty())
    }

    @Test
    fun hiddenVideosAndChannels_stayOut() = runTest {
        watch("seed", "UCx")
        extractor.mixes["seed"] = listOf(video("seed"), video("a"), video("b", "UCbad"), video("c"))
        memory.hideVideo("a")
        memory.hideChannel("UCbad")

        assertEquals(listOf("c"), repository.forYou().map { it.id })
    }

    private class MixExtractor : VideoExtractor {
        val mixes = mutableMapOf<String, List<VideoSummary>>()
        val channelUploads = mutableMapOf<String, List<VideoSummary>>()
        val mixCalls = mutableListOf<String>()
        val channelCalls = mutableListOf<String>()
        val failingMixes = mutableSetOf<String>()
        var failure: Exception? = null
        val avatars = mutableMapOf<String, List<Thumbnail>>()
        val avatarCalls = mutableListOf<String>()

        override suspend fun channelAvatars(channelId: String): List<Thumbnail> {
            avatarCalls += channelId
            failure?.let { throw it }
            return avatars[channelId].orEmpty()
        }

        override suspend fun mix(videoId: String): List<VideoSummary> {
            mixCalls += videoId
            failure?.let { throw it }
            if (videoId in failingMixes) throw ExtractorException.Network("mix failed")
            return mixes[videoId].orEmpty()
        }

        override suspend fun channelFeed(channelId: String): List<VideoSummary> {
            channelCalls += channelId
            failure?.let { throw it }
            return channelUploads[channelId].orEmpty()
        }

        override suspend fun getVideo(videoId: String): ResolvedVideo = throw NotImplementedError()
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
