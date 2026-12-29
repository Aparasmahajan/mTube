package com.utube.core.extractor.account

import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.di.ExtractorDispatcher
import com.utube.core.extractor.music.path
import com.utube.core.network.UserAgents
import java.io.IOException
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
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
 * Talks to youtube.com's InnerTube API as the desktop `WEB` client, signed in with a browser
 * session's cookies, the way the website itself does. Without credentials it asks as a visitor.
 *
 * Signed-in calls carry the cookies plus a `SAPISIDHASH` authorization: a SHA-1 over a timestamp,
 * the `SAPISID` cookie and the origin. Responses are requested in English so counts and
 * durations parse the same everywhere.
 */
@Singleton
internal class InnerTubeWebClient @Inject constructor(
    private val http: OkHttpClient,
    @ExtractorDispatcher private val dispatcher: CoroutineDispatcher,
) {
    /** Base URL; tests point it at a MockWebServer. */
    internal var baseUrl: HttpUrl = "https://www.youtube.com/youtubei/v1/".toHttpUrl()

    /** Seconds since the epoch; tests fix it. */
    internal var clock: () -> Long = { System.currentTimeMillis() / 1000 }

    suspend fun post(
        endpoint: String,
        credentials: YouTubeCredentials?,
        body: JsonObjectBuilder.() -> Unit = {},
    ): JsonElement = withContext(dispatcher) {
        val url = baseUrl.newBuilder()
            .addPathSegments(endpoint)
            .addQueryParameter("prettyPrint", "false")
            .build()
        val payload = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", CLIENT_NAME)
                    put("clientVersion", CLIENT_VERSION)
                    put("hl", "en")
                    put("gl", "US")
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
            .header("X-Origin", ORIGIN)
            .header("Referer", "$ORIGIN/")
            .header("X-YouTube-Client-Name", CLIENT_ID)
            .header("X-YouTube-Client-Version", CLIENT_VERSION)
            .apply {
                if (credentials == null) return@apply
                header("X-Goog-AuthUser", credentials.authUser.toString())
                header("X-YouTube-Bootstrap-Logged-In", "true")
                header("Cookie", credentials.cookies)
                authorization(credentials, clock())?.let { header("Authorization", it) }
                credentials.pageId?.let { header("X-Goog-PageId", it) }
            }
            .build()

        val text = try {
            http.newCall(request).execute().use { response ->
                if (credentials != null && (response.code == 401 || response.code == 403)) throw ExtractorException.SignedOut("YouTube refused the sign-in (HTTP ${response.code})")
                if (!response.isSuccessful) throw ExtractorException.Network("YouTube returned HTTP ${response.code} for $endpoint")
                response.body?.string() ?: throw ExtractorException.Network("Empty response for $endpoint")
            }
        } catch (e: IOException) {
            throw ExtractorException.Network("Could not reach YouTube: ${e.message}", e)
        }
        val json = try {
            Json.parseToJsonElement(text)
        } catch (e: SerializationException) {
            throw ExtractorException.ParsingFailed("YouTube sent invalid JSON for $endpoint", e)
        }
        if (credentials != null && isLoggedOut(json)) throw ExtractorException.SignedOut()
        json
    }

    internal companion object {
        const val CLIENT_NAME = "WEB"
        const val CLIENT_ID = "1"
        const val CLIENT_VERSION = "2.20241126.01.00"
        const val ORIGIN = "https://www.youtube.com"
        private val JSON_TYPE = "application/json".toMediaType()

        /** YouTube says so in every response: `responseContext.mainAppWebResponseContext.loggedOut`. */
        fun isLoggedOut(json: JsonElement): Boolean =
            (json.path("responseContext", "mainAppWebResponseContext", "loggedOut") as? JsonPrimitive)?.content == "true"

        /**
         * The `Authorization` header the website sends: one `SAPISIDHASH` and, when those cookies
         * exist, the first- and third-party variants. Null when the cookies hold none of them.
         * YouTube only takes hashes made for the [origin] the request names.
         */
        fun authorization(credentials: YouTubeCredentials, timestamp: Long, origin: String = ORIGIN): String? {
            val cookies = credentials.cookieMap
            val sapisid = cookies[YouTubeCredentials.SAPISID] ?: cookies[YouTubeCredentials.SECURE_3P_APISID]
            val parts = listOfNotNull(
                sapisid?.let { "SAPISIDHASH ${sidHash(it, timestamp, origin)}" },
                cookies[YouTubeCredentials.SECURE_1P_APISID]?.let { "SAPISID1PHASH ${sidHash(it, timestamp, origin)}" },
                cookies[YouTubeCredentials.SECURE_3P_APISID]?.let { "SAPISID3PHASH ${sidHash(it, timestamp, origin)}" },
            )
            return parts.takeIf { it.isNotEmpty() }?.joinToString(" ")
        }

        private fun sidHash(sid: String, timestamp: Long, origin: String): String {
            val digest = MessageDigest.getInstance("SHA-1").digest("$timestamp $sid $origin".toByteArray())
            return "${timestamp}_" + digest.joinToString("") { "%02x".format(it) }
        }
    }
}
