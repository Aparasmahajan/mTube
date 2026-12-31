package com.utube.core.integrations

import java.io.IOException
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class FreeSourcesTest {

    private val server = MockWebServer().apply { start() }
    private val archive = ArchiveClient(OkHttpClient(), server.url("/"))
    private val jamendo = JamendoClient(OkHttpClient(), server.url("/v3.0/"))
    private val answers = mutableMapOf<String, String>()

    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) =
                answers.entries.firstOrNull { request.path!!.startsWith(it.key) }?.let { MockResponse().setBody(it.value) } ?: MockResponse().setResponseCode(503)
        }
    }

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun archive_listsTheGoodFilesOfTheArtistsReleases() = runTest {
        answers["/advancedsearch.php"] = """{"response":{"numFound":1,"docs":[{"identifier":"BrokeForFreeLayers"}]}}"""
        answers["/metadata/BrokeForFreeLayers"] = """{"metadata":{"creator":"Broke For Free"},"files":[
            {"name":"02 Knock Knock.flac","format":"24bit Flac","title":"Knock Knock","length":"156.28"},
            {"name":"02 Knock Knock.mp3","format":"VBR MP3","title":"Knock Knock","length":"02:36"},
            {"name":"CD 1/03 Budding.mp3","format":"320Kbps MP3","title":"Budding","creator":"Someone Else","length":"02:48"},
            {"name":"cover.jpg","format":"JPEG"}]}"""

        val tracks = archive.tracks("Broke \"For\" Free")

        assertEquals(
            listOf(
                FreeTrack("Knock Knock", "Broke For Free", 156, "${server.url("/")}download/BrokeForFreeLayers/02%20Knock%20Knock.flac", FreeQuality.FLAC_24, "Internet Archive", "${server.url("/")}details/BrokeForFreeLayers", true),
                FreeTrack("Budding", "Someone Else", 168, "${server.url("/")}download/BrokeForFreeLayers/CD%201/03%20Budding.mp3", FreeQuality.MP3_320, "Internet Archive", "${server.url("/")}details/BrokeForFreeLayers", true),
            ),
            tracks,
        )
        val query = server.takeRequest().requestUrl!!.queryParameter("q")!!
        assertTrue("open uploads aren't searched: $query", "AND collection:netlabels AND" in query)
        assertTrue("quotes can't end the name", query.startsWith("""creator:("Broke  For  Free")"""))
    }

    @Test
    fun archive_withoutTheArtist_hasNothing_andAnErrorIsAnError() = runTest {
        answers["/advancedsearch.php"] = """{"response":{"numFound":0,"docs":[]}}"""
        assertEquals(emptyList<FreeTrack>(), archive.tracks("Chart Star"))

        answers.clear()
        try {
            archive.tracks("Chart Star")
            fail("Should have thrown")
        } catch (e: IOException) {
            // as it should
        }
    }

    @Test
    fun lengths_comeInTwoWays() {
        assertEquals(168, ArchiveClient.seconds("168.83"))
        assertEquals(168, ArchiveClient.seconds("02:48"))
        assertEquals(3_768, ArchiveClient.seconds("1:02:48"))
        assertEquals(null, ArchiveClient.seconds("unknown"))
    }

    @Test
    fun jamendo_isAskedForFlac_andMayNotBeSaved() = runTest {
        answers["/v3.0/tracks/"] = """{"headers":{"status":"success","code":0,"error_message":""},"results":[{"id":"1880336","name":"Queensland",
            "duration":147,"artist_name":"Lofi Lopez","audio":"https://prod-1.storage.jamendo.com/?trackid=1880336&format=flac","shareurl":"https://www.jamendo.com/track/1880336"}]}"""

        val track = jamendo.tracks("key", "Queensland", "Lofi Lopez").single()

        assertEquals(147, track.durationSeconds)
        assertEquals("https://www.jamendo.com/track/1880336", track.page)
        assertFalse(track.canSave)
        val url = server.takeRequest().requestUrl!!
        assertEquals(listOf("key", "flac", "Lofi Lopez Queensland"), listOf("client_id", "audioformat", "search").map(url::queryParameter))
    }

    @Test
    fun jamendo_saysWhenTheKeyIsWrong() = runTest {
        answers["/v3.0/tracks/"] = """{"headers":{"status":"failed","code":5,"error_message":"Invalid Client Id"},"results":[]}"""
        try {
            jamendo.tracks("wrong", "Song", "Artist")
            fail("Should have thrown")
        } catch (e: IOException) {
            assertEquals("Jamendo: Invalid Client Id", e.message)
        }
    }
}
