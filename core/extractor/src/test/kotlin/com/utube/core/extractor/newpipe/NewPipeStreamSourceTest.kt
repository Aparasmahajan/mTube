package com.utube.core.extractor.newpipe

import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.UnavailableReason
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ParsingException
import org.schabi.newpipe.extractor.exceptions.PrivateContentException
import org.schabi.newpipe.extractor.stream.ContentAvailability
import org.schabi.newpipe.extractor.stream.StreamInfo

@OptIn(ExperimentalCoroutinesApi::class)
class NewPipeStreamSourceTest {

    private var resets = 0
    private val requestedUrls = mutableListOf<String>()
    private val askedInEnglish = mutableListOf<String>()

    private fun source(vararg responses: () -> StreamInfo) = NewPipeStreamSource(
        fetchInfo = { url -> requestedUrls += url; responses[requestedUrls.size - 1]() },
        fetchInfoInEnglish = { url -> askedInEnglish += url; throw ContentNotAvailableException("Got error LOGIN_REQUIRED: \"Sign in to confirm your age\"") },
        resetCaches = { resets++ },
        dispatcher = UnconfinedTestDispatcher(),
    )

    private val playable = { streamInfo { videoStreams = listOf(videoStream("360p", videoOnly = false)) } }

    @Test
    fun success_mapsInfoAndRequestsWatchUrl() = runTest {
        val result = source(playable).resolve("dQw4w9WgXcQ")

        assertEquals("newpipe", result.source)
        assertEquals("dQw4w9WgXcQ", result.details.id)
        assertEquals(listOf("https://www.youtube.com/watch?v=dQw4w9WgXcQ"), requestedUrls)
        assertEquals(0, resets)
    }

    @Test
    fun parsingFailure_resetsCachesAndRetriesOnce() = runTest {
        val result = source({ throw ParsingException("player JS changed") }, playable).resolve("dQw4w9WgXcQ")

        assertEquals(1, resets)
        assertEquals(2, requestedUrls.size)
        assertTrue(result.streams.isPlayable)
    }

    @Test
    fun secondParsingFailure_isReportedAsParsingFailed() = runTest {
        try {
            source({ throw ParsingException("a") }, { throw ParsingException("b") }).resolve("dQw4w9WgXcQ")
            fail("expected ParsingFailed")
        } catch (e: ExtractorException.ParsingFailed) {
            assertEquals("b", e.message)
        }
        assertEquals(1, resets)
    }

    @Test
    fun contentFailure_isNotRetried() = runTest {
        try {
            source({ throw PrivateContentException("private") }).resolve("dQw4w9WgXcQ")
            fail("expected ContentUnavailable")
        } catch (e: ExtractorException.ContentUnavailable) {
            assertEquals(UnavailableReason.PRIVATE, e.reason)
        }
        assertEquals(0, resets)
        assertEquals(1, requestedUrls.size)
    }

    @Test
    fun ageQuestion_inAnotherLanguage_isAskedAgainInEnglish() = runTest {
        try {
            source({ throw ContentNotAvailableException("Got error LOGIN_REQUIRED: \"Inicia sesión y confirma tu edad\"") }).resolve("dQw4w9WgXcQ")
            fail("expected ContentUnavailable")
        } catch (e: ExtractorException.ContentUnavailable) {
            assertEquals(UnavailableReason.AGE_RESTRICTED, e.reason)
        }
        assertEquals(requestedUrls, askedInEnglish)
        assertEquals(0, resets)
    }

    @Test
    fun upcomingPremiereWithoutStreams_isTerminalUnavailable() = runTest {
        val upcoming = { streamInfo { contentAvailability = ContentAvailability.UPCOMING } }
        try {
            source(upcoming).resolve("dQw4w9WgXcQ")
            fail("expected ContentUnavailable")
        } catch (e: ExtractorException.ContentUnavailable) {
            assertEquals(UnavailableReason.UPCOMING, e.reason)
            assertTrue(e.isTerminal)
        }
    }
}
