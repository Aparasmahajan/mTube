package com.utube.core.integrations

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SponsorBlockClientTest {

    private val server = MockWebServer().apply { start() }
    private val client = SponsorBlockClient(OkHttpClient(), server.url("/"))

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun onlyTheHashPrefixIsSent_andOnlyThisVideosSegmentsAreUsed() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """[
                  {"videoID":"other123456","segments":[{"category":"sponsor","segment":[1.0,2.0],"actionType":"skip"}]},
                  {"videoID":"aqz-KE-bpKQ","segments":[
                     {"category":"selfpromo","segment":[90.5,120.0],"actionType":"skip","UUID":"b"},
                     {"category":"sponsor","segment":[10.25,30.0],"actionType":"skip","UUID":"a"}
                  ]}
                ]""",
            ),
        )

        val segments = client.segments("aqz-KE-bpKQ", setOf("sponsor", "selfpromo"))

        val request = server.takeRequest()
        val prefix = SponsorBlockClient.hashPrefix("aqz-KE-bpKQ")
        assertEquals(4, prefix.length)
        assertEquals("/api/skipSegments/$prefix", request.requestUrl!!.encodedPath)
        assertTrue("video id must not be sent", "aqz-KE-bpKQ" !in request.requestUrl.toString())
        assertEquals("[\"selfpromo\",\"sponsor\"]", request.requestUrl!!.queryParameter("categories"))
        assertEquals(
            listOf(SkipSegment("sponsor", 10_250, 30_000), SkipSegment("selfpromo", 90_500, 120_000)),
            segments,
        )
    }

    @Test
    fun notFound_meansNoSegments() = runTest {
        server.enqueue(MockResponse().setResponseCode(404))
        assertEquals(emptyList<SkipSegment>(), client.segments("aqz-KE-bpKQ", setOf("sponsor")))
    }

    @Test
    fun failures_areSwallowed() = runTest {
        server.enqueue(MockResponse().setResponseCode(500))
        assertEquals(emptyList<SkipSegment>(), client.segments("aqz-KE-bpKQ", setOf("sponsor")))
    }

    @Test
    fun noCategories_skipsTheRequest() = runTest {
        assertEquals(emptyList<SkipSegment>(), client.segments("aqz-KE-bpKQ", emptySet()))
        assertEquals(0, server.requestCount)
    }
}
