package com.utube.core.extractor.piped

import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.model.AudioTrackKind
import com.utube.core.extractor.model.ByteRange
import com.utube.core.extractor.stream.StreamSourceSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PipedStreamSourceTest {

    private val fixture = checkNotNull(javaClass.getResourceAsStream("/piped/streams.json")).bufferedReader().readText()
    private val first = MockWebServer()
    private val second = MockWebServer()

    @Before
    fun setUp() {
        first.start()
        second.start()
    }

    @After
    fun tearDown() {
        first.shutdown()
        second.shutdown()
    }

    private fun source(enabled: Boolean = true) =
        PipedStreamSource(OkHttpClient(), StreamSourceSettings { enabled }, Dispatchers.Unconfined).apply {
            instances = listOf(first.url("/").toString(), second.url("/").toString())
        }

    @Test
    fun parsesStreamsDetailsAndRelated() {
        val video = PipedParser.resolvedVideo("testVideo01", Json.parseToJsonElement(fixture), source = "piped")
        val streams = video.streams

        assertEquals(listOf(137, 136), streams.videoOnly.map { it.itag })
        assertEquals(ByteRange(0, 740), streams.videoOnly.first().initRange)
        assertEquals(213_000L, streams.videoOnly.first().durationMs)
        assertEquals(listOf(18), streams.muxed.map { it.itag })
        assertNull("0/0 means no range", streams.muxed.single().initRange)
        assertEquals(listOf(251, 140), streams.audio.map { it.itag })
        assertEquals(AudioTrackKind.ORIGINAL, streams.audio.first().trackKind)
        assertTrue(streams.isPlayable)
        assertEquals("en", streams.subtitles.single().language)

        val details = video.details
        assertEquals("Test video", details.title)
        assertEquals("UCabcdefghijklmnopqrstuv", details.channel.id)
        assertTrue(details.channel.isVerified)
        assertEquals(213L, details.durationSeconds)
        assertEquals(listOf(0, 42), details.chapters.map { it.startSeconds })
        assertEquals(listOf("relatedId01", "liveStream1"), details.related.map { it.id })
        assertTrue(details.related[1].isLive)
        assertFalse(details.related[0].isLive)
    }

    @Test
    fun errorJson_isParsingFailure() {
        val json = Json.parseToJsonElement("""{"error": "ExtractionException", "message": "Sign in to confirm you're not a bot"}""")
        assertThrows(ExtractorException.ParsingFailed::class.java) {
            PipedParser.resolvedVideo("testVideo01", json, source = "piped")
        }
    }

    @Test
    fun failingServer_fallsThroughToNext_andIsRememberedAfter() = runTest {
        first.enqueue(MockResponse().setResponseCode(502).setBody("<html>Bad gateway</html>"))
        second.enqueue(MockResponse().setBody(fixture))
        second.enqueue(MockResponse().setBody(fixture))
        val source = source()

        assertEquals("Test video", source.resolve("testVideo01").details.title)
        assertEquals("/streams/testVideo01", second.takeRequest().path)

        source.resolve("testVideo01")
        assertEquals("the server that answered is tried first next time", 1, first.requestCount)
        assertEquals(2, second.requestCount)
    }

    @Test
    fun allServersFailing_throwsLastError() = runTest {
        first.enqueue(MockResponse().setResponseCode(500).setBody("""{"error": "x", "message": "broken"}"""))
        second.enqueue(MockResponse().setResponseCode(503).setBody("down"))

        try {
            source().resolve("testVideo01")
            throw AssertionError("expected failure")
        } catch (e: ExtractorException.Network) {
            assertTrue(e.message!!.contains("503"))
        }
    }

    @Test
    fun enabledFollowsSettings() = runTest {
        assertTrue(source(enabled = true).isEnabled())
        assertFalse(source(enabled = false).isEnabled())
    }
}
