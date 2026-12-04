package com.utube.core.integrations

import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/** One LrcLib record. [synced] is LRC text (`[mm:ss.xx] line`); either text may be missing. */
data class LrcLibLyrics(
    val synced: String?,
    val plain: String?,
    val instrumental: Boolean,
    val durationSeconds: Double?,
)

/**
 * LrcLib (https://lrclib.net): a free, open database of synced lyrics. Needs no key; the song's
 * title, artist and length are sent in clear, so lyrics only load when the lyrics page is opened.
 *
 * Unlike the other integrations this one throws on network and server failures, so the lyrics
 * page can tell "no lyrics" (null) from "couldn't check" (an [IOException]).
 */
@Singleton
class LrcLibClient internal constructor(
    private val client: OkHttpClient,
    private val baseUrl: HttpUrl,
) {
    @Inject
    constructor(client: OkHttpClient) : this(client, DEFAULT_BASE_URL.toHttpUrl())

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * The best record for a song: LrcLib's exact lookup first (it allows a couple of seconds of
     * length difference), then a search, keeping only results close to [durationSeconds].
     */
    suspend fun find(title: String, artist: String, album: String?, durationSeconds: Int?): LrcLibLyrics? =
        withContext(Dispatchers.IO) {
            exact(title, artist, album, durationSeconds) ?: search(title, artist, durationSeconds)
        }

    private fun exact(title: String, artist: String, album: String?, durationSeconds: Int?): LrcLibLyrics? {
        // The exact lookup needs every field; without a length it can't be used.
        if (durationSeconds == null) return null
        val url = baseUrl.newBuilder()
            .addPathSegments("api/get")
            .addQueryParameter("track_name", title)
            .addQueryParameter("artist_name", artist)
            .apply { if (album != null) addQueryParameter("album_name", album) }
            .addQueryParameter("duration", durationSeconds.toString())
            .build()
        val body = get(url) ?: return null
        return decode<Record>(body).toLyrics()
    }

    private fun search(title: String, artist: String, durationSeconds: Int?): LrcLibLyrics? {
        val url = baseUrl.newBuilder()
            .addPathSegments("api/search")
            .addQueryParameter("track_name", title)
            .addQueryParameter("artist_name", artist)
            .build()
        val records = get(url)?.let { decode<List<Record>>(it) }.orEmpty()
            .filter { durationSeconds == null || it.duration == null || abs(it.duration - durationSeconds) <= SEARCH_TOLERANCE_SECONDS }
        // Prefer synced lyrics, then the closest length.
        return records
            .sortedWith(
                compareByDescending<Record> { !it.syncedLyrics.isNullOrBlank() }
                    .thenBy { if (durationSeconds == null || it.duration == null) 0.0 else abs(it.duration - durationSeconds) },
            )
            .firstOrNull { it.instrumental || !it.syncedLyrics.isNullOrBlank() || !it.plainLyrics.isNullOrBlank() }
            ?.toLyrics()
    }

    /** The body, or null on 404. */
    private fun get(url: HttpUrl): String? {
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        client.newCall(request).execute().use { response ->
            if (response.code == 404) return null
            if (!response.isSuccessful) throw IOException("LrcLib HTTP ${response.code}")
            return response.body?.string() ?: throw IOException("LrcLib returned no body")
        }
    }

    private inline fun <reified T> decode(body: String): T = try {
        json.decodeFromString<T>(body)
    } catch (e: SerializationException) {
        throw IOException("Unexpected LrcLib response", e)
    } catch (e: IllegalArgumentException) {
        throw IOException("Unexpected LrcLib response", e)
    }

    @Serializable
    private data class Record(
        val duration: Double? = null,
        val instrumental: Boolean = false,
        val plainLyrics: String? = null,
        val syncedLyrics: String? = null,
    ) {
        fun toLyrics() = LrcLibLyrics(
            synced = syncedLyrics?.takeIf { it.isNotBlank() },
            plain = plainLyrics?.takeIf { it.isNotBlank() },
            instrumental = instrumental,
            durationSeconds = duration,
        )
    }

    internal companion object {
        const val DEFAULT_BASE_URL = "https://lrclib.net/"

        /** LrcLib asks clients to name themselves. */
        const val USER_AGENT = "uTube Music (open-source research client)"

        private const val SEARCH_TOLERANCE_SECONDS = 3
    }
}
