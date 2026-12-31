package com.utube.core.integrations

import com.utube.core.network.UserAgents
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Lossless music that independent artists share on Jamendo. Its terms ask for an own (free) client id, to
 * name Jamendo and link to the song's page, and not to keep copies.
 */
@Singleton
class JamendoClient internal constructor(
    private val client: OkHttpClient,
    private val baseUrl: HttpUrl,
) {
    @Inject
    constructor(client: OkHttpClient) : this(client, "https://api.jamendo.com/v3.0/".toHttpUrl())

    /** Songs by [artist] with a name like [title]. */
    suspend fun tracks(clientId: String, title: String, artist: String): List<FreeTrack> = withContext(Dispatchers.IO) {
        val url = baseUrl.newBuilder().addPathSegments("tracks/")
            .addQueryParameter("client_id", clientId)
            .addQueryParameter("format", "json")
            .addQueryParameter("search", "$artist $title")
            .addQueryParameter("type", "single albumtrack")
            .addQueryParameter("audioformat", "flac")
            .addQueryParameter("limit", "20")
            .build()
        val request = Request.Builder().url(url).header("User-Agent", UserAgents.DESKTOP).build()
        val body = client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Jamendo HTTP ${response.code}")
            response.body?.string() ?: throw IOException("Jamendo returned no body")
        }
        val answer = try {
            Json.parseToJsonElement(body)
        } catch (e: IllegalArgumentException) {
            throw IOException("Unexpected answer from Jamendo", e)
        }
        // Also a wrong or suspended client id comes as HTTP 200.
        if (answer["headers"]["code"].text != "0") throw IOException("Jamendo: ${answer["headers"]["error_message"].text}")
        (answer["results"] as? JsonArray).orEmpty().mapNotNull { track ->
            FreeTrack(
                title = track["name"].text ?: return@mapNotNull null,
                artists = track["artist_name"].text.orEmpty(),
                durationSeconds = track["duration"].text?.toIntOrNull(),
                url = track["audio"].text ?: return@mapNotNull null,
                quality = FreeQuality.FLAC,
                source = "Jamendo",
                page = track["shareurl"].text ?: "https://www.jamendo.com/track/${track["id"].text}",
                canSave = false,
            )
        }
    }
}
