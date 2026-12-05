package com.utube.core.extractor.piped

import android.util.Log
import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.di.ExtractorDispatcher
import com.utube.core.extractor.model.ResolvedVideo
import com.utube.core.extractor.stream.StreamSource
import com.utube.core.extractor.stream.StreamSourceSettings
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import kotlin.coroutines.cancellation.CancellationException

/**
 * Fallback [StreamSource] backed by a public Piped API server (`GET /streams/{id}`). Piped runs
 * the extraction on its side and serves the streams through its own proxy, so it still works
 * when YouTube breaks NewPipe on this device or blocks its IP.
 *
 * Only used when the user turns it on ([StreamSourceSettings.pipedFallbackEnabled]): the server
 * sees which videos are opened. Servers are tried in order, starting with the last one that
 * answered, and a failing server falls through to the next.
 */
@Singleton
internal class PipedStreamSource @Inject constructor(
    http: OkHttpClient,
    private val settings: StreamSourceSettings,
    @ExtractorDispatcher private val dispatcher: CoroutineDispatcher,
) : StreamSource {

    private val http = http.newBuilder().callTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS).build()

    /** API base URLs, in order of preference; tests point this at a MockWebServer. */
    internal var instances: List<String> = DEFAULT_INSTANCES

    @Volatile private var preferred: String? = null

    override val name: String = NAME

    override suspend fun isEnabled(): Boolean = settings.pipedFallbackEnabled()

    override suspend fun resolve(videoId: String): ResolvedVideo {
        val order = instances.sortedByDescending { it == preferred }
        var last: ExtractorException? = null
        for (instance in order) {
            try {
                val video = runInterruptible(dispatcher) { fetch(instance, videoId) }
                preferred = instance
                return video
            } catch (e: CancellationException) {
                throw e
            } catch (e: ExtractorException) {
                Log.w(TAG, "$instance failed for $videoId: ${e.message}")
                last = e
            }
        }
        throw last ?: ExtractorException.Network("No Piped server configured")
    }

    private fun fetch(instance: String, videoId: String): ResolvedVideo {
        val request = Request.Builder().url("${instance.trimEnd('/')}/streams/$videoId").build()
        val body = try {
            http.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                // Piped answers errors as JSON too, often with a 500; the parser reports them.
                if (!response.isSuccessful && !text.trimStart().startsWith("{")) {
                    throw ExtractorException.Network("Piped $instance answered HTTP ${response.code}")
                }
                text
            }
        } catch (e: IOException) {
            throw ExtractorException.Network("Piped $instance unreachable: ${e.message}", e)
        }
        val json = try {
            Json.parseToJsonElement(body)
        } catch (e: SerializationException) {
            throw ExtractorException.ParsingFailed("Piped $instance sent invalid JSON", e)
        } catch (e: IllegalArgumentException) {
            throw ExtractorException.ParsingFailed("Piped $instance sent invalid JSON", e)
        }
        return PipedParser.resolvedVideo(videoId, json, source = name)
    }

    companion object {
        const val NAME = "piped"
        private const val TAG = "PipedStreamSource"
        private const val TIMEOUT_SECONDS = 15L

        /** Public API servers listed by the Piped project. They come and go; Phase 7's remote config can replace this. */
        val DEFAULT_INSTANCES = listOf(
            "https://pipedapi.kavin.rocks",
            "https://pipedapi.adminforge.de",
            "https://api.piped.private.coffee",
        )
    }
}
