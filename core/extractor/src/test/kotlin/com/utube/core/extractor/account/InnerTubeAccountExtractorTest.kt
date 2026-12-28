package com.utube.core.extractor.account

import com.utube.core.extractor.ExtractorException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class InnerTubeAccountExtractorTest {

    private val server = MockWebServer()
    private lateinit var client: InnerTubeWebClient
    private lateinit var extractor: InnerTubeAccountExtractor

    private val credentials = YouTubeCredentials("SID=s; SAPISID=abcSAPISID/xyz; __Secure-1PAPISID=one1P", authUser = 1, pageId = "999")

    private fun fixture(name: String) = checkNotNull(javaClass.getResourceAsStream("/account/$name.json")).bufferedReader().readText()

    @Before
    fun setUp() {
        server.start()
        client = InnerTubeWebClient(OkHttpClient(), Dispatchers.Unconfined).apply {
            baseUrl = server.url("/youtubei/v1/")
            clock = { 1_700_000_000L }
        }
        extractor = InnerTubeAccountExtractor(client)
    }

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun shortsFeed_isAskedForAsTheIdentity() = runTest {
        server.enqueue(MockResponse().setBody("""{"sequenceContinuation":"start"}"""))
        server.enqueue(
            MockResponse().setBody(
                """{"entries":[{"command":{"reelWatchEndpoint":{"videoId":"qFC9YgMK9Ao"}}}],"continuationEndpoint":{"continuationCommand":{"token":"next"}}}""",
            ),
        )
        server.enqueue(MockResponse().setBody("""{"entries":[{"command":{"reelWatchEndpoint":{"videoId":"69cVnrGL0NQ"}}}]}"""))

        val first = extractor.shortsFeed(credentials)
        val second = extractor.shortsFeedMore(credentials, checkNotNull(first.nextPage))

        assertEquals(listOf("qFC9YgMK9Ao", "69cVnrGL0NQ"), (first.items + second.items).map { it.id })
        assertNull(second.nextPage)
        repeat(3) {
            val request = server.takeRequest()
            assertEquals(credentials.cookies, request.getHeader("Cookie"))
            assertEquals("999", request.getHeader("X-Goog-PageId"))
        }
    }

    @Test
    fun homeFeed_sendsCookiesAuthorizationAndIdentity() = runTest {
        server.enqueue(MockResponse().setBody(fixture("home")))

        val page = extractor.homeFeed(credentials)

        assertEquals(5, page.items.size)
        val request = server.takeRequest()
        assertEquals("/youtubei/v1/browse?prettyPrint=false", request.path)
        assertEquals(credentials.cookies, request.getHeader("Cookie"))
        assertEquals("1", request.getHeader("X-Goog-AuthUser"))
        assertEquals("999", request.getHeader("X-Goog-PageId"))
        assertEquals(
            "SAPISIDHASH 1700000000_99d6a760ea023b6517d72d8fdd474546caad5db5 " +
                "SAPISID1PHASH 1700000000_a67c22613ca2fcfee698952ab5d16f06122f60e5",
            request.getHeader("Authorization"),
        )
        val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals("FEwhat_to_watch", body["browseId"]!!.jsonPrimitive.content)
        val context = body["context"]!!.jsonObject
        assertEquals("999", context["user"]!!.jsonObject["onBehalfOfUser"]!!.jsonPrimitive.content)
        assertEquals("WEB", context["client"]!!.jsonObject["clientName"]!!.jsonPrimitive.content)
    }

    @Test
    fun homeFeedMore_postsTheContinuation() = runTest {
        server.enqueue(MockResponse().setBody(fixture("home")))
        server.enqueue(MockResponse().setBody(fixture("home2")))

        val more = extractor.homeFeedMore(credentials, extractor.homeFeed(credentials).nextPage!!)

        assertEquals(1, more.items.size)
        server.takeRequest()
        val body = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertEquals("4qmFsgKbARIPRkV3aGF0X3RvX3dhdGNo", body["continuation"]!!.jsonPrimitive.content)
    }

    @Test
    fun signedOutResponse_throwsSignedOut() = runTest {
        server.enqueue(MockResponse().setBody(fixture("home_logged_out")))

        val error = runCatching { extractor.homeFeed(credentials) }.exceptionOrNull()

        assertTrue(error is ExtractorException.SignedOut)
    }

    @Test
    fun unauthorized_throwsSignedOut() = runTest {
        server.enqueue(MockResponse().setResponseCode(401))

        assertTrue(runCatching { extractor.identities(credentials) }.exceptionOrNull() is ExtractorException.SignedOut)
    }

    @Test
    fun cookiesWithoutSignIn_failWithoutARequest() = runTest {
        val error = runCatching { extractor.homeFeed(YouTubeCredentials("PREF=f6=40")) }.exceptionOrNull()

        assertTrue(error is ExtractorException.SignedOut)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun authorization_needsAnApisidCookie() {
        assertNull(InnerTubeWebClient.authorization(YouTubeCredentials("SID=1"), 1))
        assertThrows(IllegalArgumentException::class.java) {
            kotlinx.coroutines.runBlocking { extractor.homeFeedMore(credentials, com.utube.core.extractor.model.PageToken(Any())) }
        }
    }

    @Test
    fun credentials_hideCookiesInToString() {
        assertTrue("abcSAPISID" !in credentials.toString())
    }

    @Test
    fun subscriptions_followsContinuationsAndDropsRepeats() = runTest {
        server.enqueue(MockResponse().setBody(fixture("channels")))
        server.enqueue(MockResponse().setBody(fixture("channels2")))

        val channels = extractor.subscriptions(credentials)

        assertEquals(listOf("Kurzgesagt", "Marques Brownlee", "Veritasium"), channels.map { it.name })
        val first = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertEquals("FEchannels", first["browseId"]!!.jsonPrimitive.content)
        val second = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertEquals("4qmFsgIcEgpGRWNoYW5uZWxz", second["continuation"]!!.jsonPrimitive.content)
        assertEquals(2, server.requestCount)
    }
}
