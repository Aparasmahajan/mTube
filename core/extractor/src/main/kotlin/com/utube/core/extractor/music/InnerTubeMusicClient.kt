package com.utube.core.extractor.music

import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.di.ExtractorDispatcher
import com.utube.core.network.UserAgents
import java.io.IOException
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Talks to YouTube Music's InnerTube API as the `WEB_REMIX` web client, without an account.
 *
 * Browse, search and queue requests need no signature or PoToken; stream URLs still come from
 * NewPipeExtractor. YouTube ties continuations to the visitor id it hands out on the first
 * response, so that id is kept and sent with every later request.
 */
@Singleton
internal class InnerTubeMusicClient @Inject constructor(
    private val http: OkHttpClient,
    @ExtractorDispatcher private val dispatcher: CoroutineDispatcher,
) {
    @Volatile
    private var visitorData: String? = null

    /** Base URL; tests point it at a MockWebServer. */
    internal var baseUrl: HttpUrl = "https://music.youtube.com/youtubei/v1/".toHttpUrl()

    /**
     * POSTs to `youtubei/v1/[endpoint]`. Browse and search continuations go in the query
     * ([queryContinuation]); `/next` takes its continuation in the body instead.
     */
    suspend fun post(
        endpoint: String,
        queryContinuation: String? = null,
        body: JsonObjectBuilder.() -> Unit = {},
    ): JsonElement = withContext(dispatcher) {
        val url = baseUrl.newBuilder()
            .addPathSegments(endpoint)
            .addQueryParameter("prettyPrint", "false")
            .apply {
                if (queryContinuation != null) {
                    // Tokens arrive already percent-encoded.
                    addEncodedQueryParameter("ctoken", queryContinuation)
                    addEncodedQueryParameter("continuation", queryContinuation)
                    addQueryParameter("type", "next")
                }
            }
            .build()
        val visitor = visitorData
        val payload = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", CLIENT_NAME)
                    put("clientVersion", CLIENT_VERSION)
                    put("hl", language())
                    put("gl", country())
                    visitor?.let { put("visitorData", it) }
                }
            }
            body()
        }
        val request = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody(JSON_TYPE))
            .header("User-Agent", UserAgents.DESKTOP)
            .header("Origin", ORIGIN)
            .header("Referer", "$ORIGIN/")
            .header("X-YouTube-Client-Name", CLIENT_ID)
            .header("X-YouTube-Client-Version", CLIENT_VERSION)
            .apply { visitor?.let { header("X-Goog-Visitor-Id", it) } }
            .build()

        val text = try {
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw ExtractorException.Network("YouTube Music returned HTTP ${response.code} for $endpoint")
                response.body?.string() ?: throw ExtractorException.Network("Empty response for $endpoint")
            }
        } catch (e: IOException) {
            throw ExtractorException.Network("Could not reach YouTube Music: ${e.message}", e)
        }
        val json = try {
            Json.parseToJsonElement(text)
        } catch (e: SerializationException) {
            throw ExtractorException.ParsingFailed("YouTube Music sent invalid JSON for $endpoint", e)
        }
        if (visitorData == null) json.path("responseContext", "visitorData").string?.let { visitorData = it }
        json
    }

    private fun language(): String = Locale.getDefault().language.ifEmpty { "en" }

    private fun country(): String = Locale.getDefault().country.takeIf { it.length == 2 } ?: "US"

    private companion object {
        const val CLIENT_NAME = "WEB_REMIX"
        const val CLIENT_ID = "67"
        const val CLIENT_VERSION = "1.20241127.01.00"
        const val ORIGIN = "https://music.youtube.com"
        val JSON_TYPE = "application/json".toMediaType()
    }
}
