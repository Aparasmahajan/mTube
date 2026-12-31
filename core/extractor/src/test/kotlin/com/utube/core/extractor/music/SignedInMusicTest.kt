package com.utube.core.extractor.music

import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.account.InnerTubeWebClient
import com.utube.core.extractor.account.YouTubeCredentials
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** YouTube Music asked as a signed-in profile, and what happens once the sign-in has expired. */
class SignedInMusicTest {

    private val server = MockWebServer()
    private val me = YouTubeCredentials("SID=s; SAPISID=abcSAPISID/xyz", authUser = 1, pageId = "999")
    private var credentials: YouTubeCredentials? = me
    private lateinit var extractor: InnerTubeMusicExtractor

    @Before
    fun setUp() {
        server.start()
        val client = InnerTubeMusicClient(OkHttpClient(), Dispatchers.Unconfined).apply {
            baseUrl = server.url("/youtubei/v1/")
            clock = { NOW }
        }
        extractor = InnerTubeMusicExtractor(client) { credentials }
    }

    @After
    fun tearDown() = server.shutdown()

    private fun fixture(name: String) = checkNotNull(javaClass.getResourceAsStream("/music/$name.json")).bufferedReader().readText()

    private fun answer(body: String) = server.enqueue(MockResponse().setBody(body))

    /** The fixture as YouTube sends it to a visitor or an account; captured ones have this trimmed away. */
    private fun answer(name: String, loggedIn: Boolean, visitor: String = "v") = answer(
        """{"responseContext":{"visitorData":"$visitor","serviceTrackingParams":[{"service":"GFEEDBACK","params":[""" +
            """{"key":"logged_in","value":"${if (loggedIn) 1 else 0}"}]}]},""" +
            fixture(name).substringAfter("{").replaceFirst("\"responseContext\"", "\"_\""),
    )

    private fun RecordedRequest.json() = Json.parseToJsonElement(body.readUtf8())

    private fun queued(vararg ids: String) = ids.joinToString(",", """{"queueDatas":[""", "]}") {
        """{"content":{"playlistPanelVideoRenderer":{"videoId":"$it","title":{"runs":[{"text":"Song $it"}]}}}}"""
    }

    @Test
    fun songsById_goneOnesDontTakeTheOthersAlong() = runTest {
        server.enqueue(MockResponse().setResponseCode(404)) // all four
        answer(queued("a", "b"))
        server.enqueue(MockResponse().setResponseCode(404)) // c and d
        server.enqueue(MockResponse().setResponseCode(404)) // c
        answer(queued("d"))

        assertEquals(listOf("Song a", "Song b", null, "Song d"), extractor.songs(listOf("a", "b", "c", "d")).map { it?.title })

        val request = server.takeRequest()
        assertEquals("/youtubei/v1/music/get_queue", request.requestUrl?.encodedPath)
        assertEquals(listOf("a", "b", "c", "d"), request.json()["videoIds"].list.map { it.string })
    }

    @Test
    fun songsById_noConnection_isAnError() = runTest {
        server.enqueue(MockResponse().setResponseCode(503))

        val error = runCatching { extractor.songs(listOf("a", "b")) }.exceptionOrNull()

        assertEquals(503, (error as ExtractorException.Network).httpCode)
    }

    @Test
    fun home_isAskedForAsTheProfile() = runTest {
        answer("home", loggedIn = true)

        val page = extractor.home()

        assertTrue(page.sections.isNotEmpty())
        assertFalse(page.isSignInExpired)
        val request = server.takeRequest()
        assertEquals(me.cookies, request.getHeader("Cookie"))
        assertEquals("1", request.getHeader("X-Goog-AuthUser"))
        assertEquals("999", request.getHeader("X-Goog-PageId"))
        assertEquals("999", request.json().path("context", "user", "onBehalfOfUser").string)
        assertEquals(InnerTubeWebClient.authorization(me, NOW, "https://music.youtube.com"), request.getHeader("Authorization"))
        assertNotEquals("the hash is for this site", InnerTubeWebClient.authorization(me, NOW), request.getHeader("Authorization"))
    }

    @Test
    fun withoutAnAccount_nothingSaysWhoAsks() = runTest {
        credentials = null
        answer("home", loggedIn = false)

        assertFalse(extractor.home().isSignInExpired)

        val request = server.takeRequest()
        listOf("Cookie", "Authorization", "X-Goog-AuthUser").forEach { assertNull(it, request.getHeader(it)) }
        assertEquals(1, server.requestCount)
    }

    @Test
    fun expiredSignIn_homeIsAVisitors_andSaysSo() = runTest {
        answer("home", loggedIn = false)
        answer("home", loggedIn = false)

        val page = extractor.home()

        assertTrue(page.sections.isNotEmpty())
        assertTrue(page.isSignInExpired)
        assertEquals(me.cookies, server.takeRequest().getHeader("Cookie"))
        assertNull(server.takeRequest().getHeader("Cookie"))
    }

    @Test
    fun refusedSignIn_radiosGoOnAsAVisitor() = runTest {
        server.enqueue(MockResponse().setResponseCode(401))
        answer("next", loggedIn = false)

        assertTrue(extractor.queue("dQw4w9WgXcQ", null).tracks.isNotEmpty())

        server.takeRequest()
        assertNull(server.takeRequest().getHeader("Cookie"))
    }

    @Test
    fun otherFailures_arentTakenForAnExpiredSignIn() = runTest {
        server.enqueue(MockResponse().setResponseCode(500))

        assertTrue(runCatching { extractor.home() }.exceptionOrNull() is ExtractorException.Network)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun visitorIds_arentSharedBetweenAccountAndVisitor() = runTest {
        answer("home", loggedIn = true, visitor = "mine")
        answer("home", loggedIn = false, visitor = "visitor")
        answer("home2", loggedIn = true)
        answer("home2", loggedIn = false)

        extractor.home()
        credentials = null
        extractor.home()
        credentials = me
        extractor.homeMore("token")
        credentials = null
        extractor.homeMore("token")

        assertEquals(listOf(null, null, "mine", "visitor"), List(4) { server.takeRequest().getHeader("X-Goog-Visitor-Id") })
    }

    @Test
    fun lyrics_dontNeedTheAccount() = runTest {
        answer("next", loggedIn = false)
        answer("lyrics", loggedIn = false)

        extractor.lyrics("dQw4w9WgXcQ")

        repeat(2) { assertNull(server.takeRequest().getHeader("Cookie")) }
    }

    /** Written by hand after the visitor's: there was no account to capture one from. */
    @Test
    fun suggestions_includeEarlierSearches() = runTest {
        answer(
            """{"contents":[{"searchSuggestionsSectionRenderer":{"contents":[
                {"historySuggestionRenderer":{"suggestion":{"runs":[{"text":"daft punk"}]},"navigationEndpoint":{"searchEndpoint":{"query":"daft punk"}}}},
                {"searchSuggestionRenderer":{"suggestion":{"runs":[{"text":"daft"}]},"navigationEndpoint":{"searchEndpoint":{"query":"daft"}}}}
            ]}}]}""",
        )

        assertEquals(listOf("daft punk", "daft"), extractor.suggestions("da").queries)
        assertEquals(me.cookies, server.takeRequest().getHeader("Cookie"))
    }

    private companion object {
        const val NOW = 1_700_000_000L
    }
}
