package com.utube.core.extractor.music

import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.account.InnerTubeWebClient
import com.utube.core.extractor.account.YouTubeCredentials
import com.utube.core.extractor.di.ExtractorDispatcher
import com.utube.core.network.UserAgents
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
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
 * Talks to YouTube Music's InnerTube API as the `WEB_REMIX` web client: as a
 * visitor, or signed in with a browser session's cookies the way the website is.
 *
 * Browse, search and queue requests need no signature or PoToken; stream URLs still come from
 * NewPipeExtractor. YouTube ties continuations to the visitor id it hands out on the first
 * response, so that id is kept and sent with every later request. Each account has its own, so
 * what's asked as a visitor isn't tied to one.
 */
@Singleton
internal class InnerTubeMusicClient @Inject constructor(
    private val http: OkHttpClient,
    @ExtractorDispatcher private val dispatcher: CoroutineDispatcher,
) {
    /** Visitor ids by account; a visitor's own is under "". */
    private val visitorData = ConcurrentHashMap<String, String>()

    /** Base URL; tests point it at a MockWebServer. */
    internal var baseUrl: HttpUrl = "https://music.youtube.com/youtubei/v1/".toHttpUrl()

    /** Seconds since the epoch; tests fix it. */
    internal var clock: () -> Long = { System.currentTimeMillis() / 1000 }

    /**
     * POSTs to `youtubei/v1/[endpoint]`. Browse and search continuations go in the query
     * ([queryContinuation]); `/next` takes its continuation in the body instead.
     *
     * With [credentials] it throws [ExtractorException.SignedOut] once YouTube no longer accepts them.
     */
    suspend fun post(
        endpoint: String,
        queryContinuation: String? = null,
        credentials: YouTubeCredentials? = null,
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
        val account = credentials?.let { "${it.cookies.hashCode()}/${it.authUser}/${it.pageId.orEmpty()}" }.orEmpty()
        val visitor = visitorData[account]
        val payload = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", CLIENT_NAME)
                    put("clientVersion", CLIENT_VERSION)
                    put("hl", language())
                    put("gl", country())
                    visitor?.let { put("visitorData", it) }
                }
                credentials?.pageId?.let { pageId -> putJsonObject("user") { put("onBehalfOfUser", pageId) } }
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
            .apply {
                visitor?.let { header("X-Goog-Visitor-Id", it) }
                if (credentials == null) return@apply
                header("X-Origin", ORIGIN)
                header("X-Goog-AuthUser", credentials.authUser.toString())
                header("Cookie", credentials.cookies)
                InnerTubeWebClient.authorization(credentials, clock(), ORIGIN)?.let { header("Authorization", it) }
                credentials.pageId?.let { header("X-Goog-PageId", it) }
            }
            .build()

        val text = try {
            http.newCall(request).execute().use { response ->
                if (credentials != null && (response.code == 401 || response.code == 403)) throw ExtractorException.SignedOut("YouTube Music refused the sign-in (HTTP ${response.code})")
                if (!response.isSuccessful) throw ExtractorException.Network("YouTube Music returned HTTP ${response.code} for $endpoint", httpCode = response.code)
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
        if (credentials != null && isLoggedOut(json)) throw ExtractorException.SignedOut()
        if (visitor == null) json.path("responseContext", "visitorData").string?.let { visitorData.putIfAbsent(account, it) }
        json
    }

    private fun language(): String = Locale.getDefault().language.ifEmpty { "en" }

    private fun country(): String = Locale.getDefault().country.takeIf { it.length == 2 } ?: "US"

    internal companion object {
        /**
         * Cookies that no longer work get an ordinary visitor's answer, with HTTP 200. Only the tracking
         * parameters tell: `logged_in` is "0" (there's no `loggedOut` flag as on youtube.com).
         */
        fun isLoggedOut(json: JsonElement): Boolean = json.path("responseContext", "serviceTrackingParams").list
            .flatMap { it["params"].list }
            .any { it["key"].string == "logged_in" && it["value"].string == "0" }

        const val CLIENT_NAME = "WEB_REMIX"
        const val CLIENT_ID = "67"
        const val CLIENT_VERSION = "1.20241127.01.00"
        const val ORIGIN = "https://music.youtube.com"
        private val JSON_TYPE = "application/json".toMediaType()
    }
}
