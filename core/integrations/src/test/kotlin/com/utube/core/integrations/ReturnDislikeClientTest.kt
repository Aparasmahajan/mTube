package com.utube.core.integrations

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReturnDislikeClientTest {

    private val server = MockWebServer().apply { start() }
    private val client = ReturnDislikeClient(OkHttpClient(), server.url("/"))

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun votes_areParsed() = runTest {
        server.enqueue(MockResponse().setBody("""{"id":"x","likes":1200,"dislikes":34,"rating":4.8,"viewCount":9,"deleted":false}"""))

        assertEquals(VoteCounts(1200, 34), client.votes("aqz-KE-bpKQ"))
        assertEquals("/votes?videoId=aqz-KE-bpKQ", server.takeRequest().path)
    }

    @Test
    fun errors_giveNull() = runTest {
        server.enqueue(MockResponse().setResponseCode(400))
        assertNull(client.votes("bad"))
    }
}
