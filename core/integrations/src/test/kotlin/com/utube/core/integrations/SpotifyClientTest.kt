package com.utube.core.integrations

import java.io.IOException
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SpotifyClientTest {

    private val server = MockWebServer().apply { start() }
    private val client = SpotifyClient(OkHttpClient(), server.url("/"))
    private val link = SpotifyClient.Link("playlist", "37i9dQZF1DX4UtSsGT1Sbe")

    @After
    fun tearDown() = server.shutdown()

    private fun page(pageProps: String) =
        server.enqueue(MockResponse().setBody("""<html><script id="__NEXT_DATA__" type="application/json">{"props":{"pageProps":$pageProps}}</script></html>"""))

    private fun track(title: String, artists: String, type: String = "track") =
        """{"uri":"spotify:track:x","title":"$title","subtitle":"$artists","duration":225834,"entityType":"$type"}"""

    private fun list(vararg tracks: String) =
        page("""{"state":{"data":{"entity":{"type":"playlist","name":"All Out 80s","trackList":[${tracks.joinToString(",")}]}}}}""")

    @Test
    fun aPlaylist_isReadFromItsEmbedPage() = runTest {
        list(track("BbY WOW", "KAROL G,\u00a0Judeline"), track("A talk", "Someone", type = "episode"))

        val list = client.list(link)!!

        assertEquals("/embed/playlist/37i9dQZF1DX4UtSsGT1Sbe", server.takeRequest().path)
        assertEquals("All Out 80s", list.name)
        assertEquals(listOf(SpotifyTrack("BbY WOW", "KAROL G, Judeline", 225)), list.tracks)
        assertFalse(list.isCutOff)
    }

    @Test
    fun aHundredSongs_mayNotBeAll() = runTest {
        list(*Array(100) { track("Song $it", "Artist") })

        assertTrue(client.list(link)!!.isCutOff)
    }

    @Test
    fun aMissingList_isNull_andAnotherPageAnError() = runTest {
        page("""{"status":404,"title":"Page not found"}""")
        assertNull(client.list(link))

        server.enqueue(MockResponse().setBody("<html>Something else</html>"))
        try {
            client.list(link)
            fail("expected an IOException")
        } catch (expected: IOException) {
            // As it should.
        }
    }

    @Test
    fun links_asSharedByTheAppAndTheWebsite() {
        assertEquals(link, SpotifyClient.parseLink("https://open.spotify.com/playlist/37i9dQZF1DX4UtSsGT1Sbe?si=abc"))
        assertEquals(link, SpotifyClient.parseLink("Listen: https://open.spotify.com/intl-de/playlist/37i9dQZF1DX4UtSsGT1Sbe"))
        assertEquals(link, SpotifyClient.parseLink("https://open.spotify.com/user/someone/playlist/37i9dQZF1DX4UtSsGT1Sbe"))
        assertEquals(link, SpotifyClient.parseLink("spotify:playlist:37i9dQZF1DX4UtSsGT1Sbe"))
        assertEquals("album", SpotifyClient.parseLink("https://open.spotify.com/album/4LH4d3cOWNNsVw41Gqt2kv")?.kind)
        assertNull(SpotifyClient.parseLink("https://open.spotify.com/track/3h5T5JypYU7huFiVYhv1dr"))
        assertNull(SpotifyClient.parseLink("https://music.youtube.com/playlist?list=PLabc"))
    }
}
