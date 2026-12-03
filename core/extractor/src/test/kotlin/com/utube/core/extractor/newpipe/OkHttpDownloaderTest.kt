package com.utube.core.extractor.newpipe

import com.utube.core.network.UserAgents
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException

class OkHttpDownloaderTest {

    private val server = MockWebServer()
    private val downloader = OkHttpDownloader(OkHttpClient())

    @Before
    fun start() = server.start()

    @After
    fun stop() = server.shutdown()

    @Test
    fun get_sendsDefaultUserAgentAndMapsResponse() {
        server.enqueue(MockResponse().setBody("hello").addHeader("X-Test", "1"))

        val response = downloader.execute(Request.newBuilder().get(server.url("/a").toString()).build())

        assertEquals(200, response.responseCode())
        assertEquals("hello", response.responseBody())
        assertEquals(listOf("1"), response.responseHeaders()["x-test"])
        assertEquals(server.url("/a").toString(), response.latestUrl())
        assertEquals(UserAgents.DESKTOP, server.takeRequest().getHeader("User-Agent"))
    }

    @Test
    fun extractorHeaders_overrideDefaults() {
        server.enqueue(MockResponse())

        downloader.execute(
            Request.newBuilder()
                .get(server.url("/").toString())
                .setHeader("User-Agent", "com.google.visionos.youtube/1.04")
                .addHeader("X-Goog-Api-Format-Version", "2")
                .build(),
        )

        val recorded = server.takeRequest()
        assertEquals("com.google.visionos.youtube/1.04", recorded.getHeader("User-Agent"))
        assertEquals(1, recorded.headers.values("User-Agent").size)
        assertEquals("2", recorded.getHeader("X-Goog-Api-Format-Version"))
    }

    @Test
    fun post_sendsBody() {
        server.enqueue(MockResponse().setBody("{}"))

        downloader.execute(
            Request.newBuilder().post(server.url("/youtubei/v1/player").toString(), """{"videoId":"x"}""".toByteArray()).build(),
        )

        val recorded = server.takeRequest()
        assertEquals("POST", recorded.method)
        assertEquals("""{"videoId":"x"}""", recorded.body.readUtf8())
    }

    @Test
    fun postWithoutBody_sendsEmptyBody() {
        server.enqueue(MockResponse())

        downloader.execute(Request.newBuilder().post(server.url("/").toString(), null).build())

        assertEquals(0L, server.takeRequest().bodySize)
    }

    @Test(expected = ReCaptchaException::class)
    fun tooManyRequests_becomesReCaptcha() {
        server.enqueue(MockResponse().setResponseCode(429))
        downloader.execute(Request.newBuilder().get(server.url("/").toString()).build())
    }

    @Test
    fun httpErrors_areReturnedNotThrown() {
        server.enqueue(MockResponse().setResponseCode(403).setBody("forbidden"))

        val response = downloader.execute(Request.newBuilder().get(server.url("/").toString()).build())

        assertEquals(403, response.responseCode())
    }
}
