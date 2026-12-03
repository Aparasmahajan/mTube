package com.utube.core.download

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Fetches a googlevideo stream into a file in [chunkSize] Range requests: whole-file requests
 * are throttled to playback speed, ranged ones are not. Resumes from whatever is already in the
 * file, so a retried worker continues where it stopped.
 */
internal class ChunkedDownloader(
    private val client: OkHttpClient,
    private val userAgent: String,
    private val chunkSize: Long = DEFAULT_CHUNK_SIZE,
) {
    /**
     * @param totalBytes the stream's length if known; otherwise chunks are fetched until the
     *   server reports the end.
     * @param onBytes called with the number of new bytes after each buffer is written.
     */
    suspend fun download(url: String, totalBytes: Long?, target: File, onBytes: suspend (Long) -> Unit) {
        var position = if (target.exists()) target.length() else 0L
        if (position > 0) onBytes(position)
        var length = totalBytes
        FileOutputStream(target, /* append = */ true).use { out ->
            while (length == null || position < length) {
                currentCoroutineContext().ensureActive()
                val end = position + chunkSize - 1
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", userAgent)
                    .header("Range", "bytes=$position-${length?.let { minOf(end, it - 1) } ?: end}")
                    .build()
                client.newCall(request).execute().use { response ->
                    if (response.code == 416) return // asked past the end: already complete
                    if (response.code != 206 && response.code != 200) throw IOException("HTTP ${response.code}")
                    if (length == null) {
                        length = response.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull()
                    }
                    val body = response.body ?: throw IOException("Empty body")
                    if (response.code == 200 && position > 0) {
                        throw IOException("Server ignored the Range header")
                    }
                    var received = 0L
                    body.byteStream().use { input ->
                        val buffer = ByteArray(BUFFER_SIZE)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            out.write(buffer, 0, read)
                            received += read
                            position += read
                            onBytes(read.toLong())
                        }
                    }
                    if (response.code == 200 || received == 0L) {
                        length = position // whole file in one response, or nothing left
                    }
                }
            }
        }
    }

    companion object {
        /** Under YouTube's ~10 MB per-request limit for unthrottled ranges. */
        const val DEFAULT_CHUNK_SIZE = 9_000_000L
        private const val BUFFER_SIZE = 64 * 1024
    }
}
