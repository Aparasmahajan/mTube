package com.utube.core.data.repository

import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.VideoExtractor
import com.utube.core.extractor.model.FeedKind
import com.utube.core.extractor.model.PageToken
import com.utube.core.extractor.model.ResolvedVideo
import com.utube.core.extractor.model.SearchFilter
import com.utube.core.extractor.model.SearchPage
import com.utube.core.extractor.model.VideoPage
import com.utube.core.testing.testResolvedVideo
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Test

class CachingStreamRepositoryTest {

    private var now = 0L
    private val extractor = CountingExtractor()
    private val repository = CachingStreamRepository(extractor) { now }

    @Test
    fun repeatedRequest_isServedFromMemory() = runTest {
        val first = repository.getVideo("a")
        val second = repository.getVideo("a")

        assertSame(first, second)
        assertEquals(1, extractor.calls["a"])
    }

    @Test
    fun refresh_bypassesAndReplacesTheCache() = runTest {
        repository.getVideo("a")
        val refreshed = repository.getVideo("a", refresh = true)

        assertEquals(2, extractor.calls["a"])
        assertSame(refreshed, repository.getVideo("a"))
    }

    @Test
    fun expiredEntries_areResolvedAgain() = runTest {
        repository.getVideo("a")
        now += CachingStreamRepository.TTL_MS

        repository.getVideo("a")

        assertEquals(2, extractor.calls["a"])
    }

    @Test
    fun leastRecentlyUsed_isEvictedBeyondCapacity() = runTest {
        repository.getVideo("first")
        repeat(CachingStreamRepository.MAX_ENTRIES) { repository.getVideo("v$it") }

        repository.getVideo("first")

        assertEquals(2, extractor.calls["first"])
    }

    @Test
    fun failures_areNotCached() = runTest {
        extractor.failNext = ExtractorException.Network("offline")
        try {
            repository.getVideo("a")
            fail("expected failure")
        } catch (expected: ExtractorException.Network) {
        }

        repository.getVideo("a")

        assertEquals(2, extractor.calls["a"])
    }

    private class CountingExtractor : VideoExtractor {
        val calls = mutableMapOf<String, Int>()
        var failNext: Exception? = null

        override suspend fun getVideo(videoId: String): ResolvedVideo {
            calls[videoId] = (calls[videoId] ?: 0) + 1
            failNext?.let { failNext = null; throw it }
            return testResolvedVideo(videoId)
        }

        override suspend fun search(query: String, filter: SearchFilter): SearchPage = throw NotImplementedError()
        override suspend fun searchMore(page: PageToken): SearchPage = throw NotImplementedError()
        override suspend fun searchSuggestions(query: String): List<String> = throw NotImplementedError()
        override suspend fun feed(kind: FeedKind): VideoPage = throw NotImplementedError()
        override suspend fun feedMore(page: PageToken): VideoPage = throw NotImplementedError()
        override suspend fun getChannel(channelId: String) = throw NotImplementedError()
        override suspend fun channelVideosMore(page: PageToken): VideoPage = throw NotImplementedError()
        override suspend fun channelFeed(channelId: String) = throw NotImplementedError()
        override suspend fun getPlaylist(playlistId: String) = throw NotImplementedError()
        override suspend fun playlistMore(page: PageToken): VideoPage = throw NotImplementedError()
    }
}
