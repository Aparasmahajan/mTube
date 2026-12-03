package com.utube.core.download

import java.io.File
import java.io.IOException
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ChunkedDownloaderTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val content = ByteArray(2_500) { (it % 251).toByte() }
    private val ranges = mutableListOf<String>()
    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val range = request.getHeader("Range") ?: return MockResponse().setBody(Buffer().write(content))
                synchronized(ranges) { ranges += range }
                val (start, end) = range.removePrefix("bytes=").split("-").map { it.toInt() }
                if (start >= content.size) return MockResponse().setResponseCode(416)
                val last = minOf(end, content.size - 1)
                return MockResponse()
                    .setResponseCode(206)
                    .setHeader("Content-Range", "bytes $start-$last/${content.size}")
                    .setBody(Buffer().write(content.copyOfRange(start, last + 1)))
            }
        }
        start()
    }
    private val downloader = ChunkedDownloader(OkHttpClient(), "test", chunkSize = 1_000)

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun knownLength_isFetchedInRangeChunks() = runTest {
        val file = tmp.newFile()
        var reported = 0L

        downloader.download(server.url("/s").toString(), content.size.toLong(), file) { reported += it }

        assertArrayEquals(content, file.readBytes())
        assertEquals(listOf("bytes=0-999", "bytes=1000-1999", "bytes=2000-2499"), ranges)
        assertEquals(content.size.toLong(), reported)
    }

    @Test
    fun unknownLength_isLearnedFromContentRange() = runTest {
        val file = tmp.newFile()
        downloader.download(server.url("/s").toString(), null, file) {}
        assertArrayEquals(content, file.readBytes())
        assertEquals(3, ranges.size)
    }

    @Test
    fun partialFile_resumesWhereItStopped() = runTest {
        val file = File(tmp.root, "part").apply { writeBytes(content.copyOfRange(0, 1_500)) }
        var reported = 0L

        downloader.download(server.url("/s").toString(), content.size.toLong(), file) { reported += it }

        assertArrayEquals(content, file.readBytes())
        assertEquals(listOf("bytes=1500-2499"), ranges)
        assertEquals("existing bytes count as progress", content.size.toLong(), reported)
    }

    @Test(expected = IOException::class)
    fun httpErrors_throw() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = MockResponse().setResponseCode(403)
        }
        downloader.download(server.url("/s").toString(), 10, tmp.newFile()) {}
    }
}
