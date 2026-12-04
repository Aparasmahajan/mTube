package com.utube.core.integrations

import java.io.IOException
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class LrcLibClientTest {

    private val server = MockWebServer().apply { start() }
    private val client = LrcLibClient(OkHttpClient(), server.url("/"))

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun exactLookup_sendsAllFieldsAndReadsTheRecord() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """{"id":1,"trackName":"Song","artistName":"Artist","albumName":"Album","duration":201.0,
                   "instrumental":false,"plainLyrics":"Hello\nWorld","syncedLyrics":"[00:01.00] Hello\n[00:02.50] World"}""",
            ),
        )

        val lyrics = client.find("Song", "Artist", "Album", 200)

        val url = server.takeRequest().requestUrl!!
        assertEquals("/api/get", url.encodedPath)
        assertEquals("Song", url.queryParameter("track_name"))
        assertEquals("Artist", url.queryParameter("artist_name"))
        assertEquals("Album", url.queryParameter("album_name"))
        assertEquals("200", url.queryParameter("duration"))
        assertEquals(LrcLibLyrics("[00:01.00] Hello\n[00:02.50] World", "Hello\nWorld", false, 201.0), lyrics)
    }

    @Test
    fun exactMiss_fallsBackToSearch_preferringSyncedAndCloseLengths() = runTest {
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(
            MockResponse().setBody(
                """[
                  {"duration":320.0,"instrumental":false,"plainLyrics":"live","syncedLyrics":"[00:01.00] live"},
                  {"duration":199.0,"instrumental":false,"plainLyrics":"plain only","syncedLyrics":null},
                  {"duration":202.0,"instrumental":false,"plainLyrics":"studio","syncedLyrics":"[00:01.00] studio"}
                ]""",
            ),
        )

        val lyrics = client.find("Song", "Artist", null, 200)

        server.takeRequest()
        val search = server.takeRequest().requestUrl!!
        assertEquals("/api/search", search.encodedPath)
        assertNull(search.queryParameter("duration"))
        assertEquals("[00:01.00] studio", lyrics?.synced)
    }

    @Test
    fun unknownLength_skipsTheExactLookup() = runTest {
        server.enqueue(MockResponse().setBody("""[{"duration":100.0,"instrumental":true}]"""))

        val lyrics = client.find("Song", "Artist", "Album", null)

        assertEquals("/api/search", server.takeRequest().requestUrl!!.encodedPath)
        assertEquals(1, server.requestCount)
        assertTrue(lyrics!!.instrumental)
    }

    @Test
    fun nothingFound_isNull() = runTest {
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(MockResponse().setBody("[]"))

        assertNull(client.find("Song", "Artist", null, 200))
    }

    @Test
    fun serverErrors_areThrown() = runTest {
        server.enqueue(MockResponse().setResponseCode(503))

        try {
            client.find("Song", "Artist", null, 200)
            fail("expected an IOException")
        } catch (expected: IOException) {
            assertTrue("503" in expected.message.orEmpty())
        }
    }
}
