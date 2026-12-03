package com.utube.core.integrations

import android.util.Log
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/** A community-submitted segment to skip, in milliseconds. */
data class SkipSegment(
    /** SponsorBlock category, e.g. "sponsor", "selfpromo", "intro". */
    val category: String,
    val startMs: Long,
    val endMs: Long,
)

/**
 * SponsorBlock (https://sponsor.ajay.app). Uses the hash-prefix endpoint: only the first four hex
 * characters of SHA-256(videoId) are sent, so the server can't tell which video is being watched.
 */
@Singleton
class SponsorBlockClient internal constructor(
    private val client: OkHttpClient,
    private val baseUrl: HttpUrl,
) {
    @Inject
    constructor(client: OkHttpClient) : this(client, DEFAULT_BASE_URL.toHttpUrl())

    private val json = Json { ignoreUnknownKeys = true }

    /** Skip segments for [videoId] in [categories]; empty when there are none or the service fails. */
    suspend fun segments(videoId: String, categories: Set<String>): List<SkipSegment> {
        if (categories.isEmpty()) return emptyList()
        return withContext(Dispatchers.IO) {
            runCatching { fetch(videoId, categories) }
                .onFailure { Log.w(TAG, "SponsorBlock lookup failed for $videoId: $it") }
                .getOrDefault(emptyList())
        }
    }

    private fun fetch(videoId: String, categories: Set<String>): List<SkipSegment> {
        val url = baseUrl.newBuilder()
            .addPathSegments("api/skipSegments")
            .addPathSegment(hashPrefix(videoId))
            .addQueryParameter("categories", categories.sorted().joinToString(",", "[", "]") { "\"$it\"" })
            .addQueryParameter("actionTypes", "[\"skip\"]")
            .build()
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (response.code == 404) return emptyList() // no segments for any video with this prefix
            check(response.isSuccessful) { "HTTP ${response.code}" }
            val videos = json.decodeFromString<List<VideoSegments>>(response.body!!.string())
            return videos.firstOrNull { it.videoID == videoId }?.segments.orEmpty()
                .filter { it.segment.size == 2 && it.segment[1] > it.segment[0] }
                .map { SkipSegment(it.category, (it.segment[0] * 1000).toLong(), (it.segment[1] * 1000).toLong()) }
                .sortedBy { it.startMs }
        }
    }

    @Serializable
    private data class VideoSegments(val videoID: String, val segments: List<Segment> = emptyList())

    @Serializable
    private data class Segment(val category: String, val segment: List<Double>, val actionType: String = "skip")

    internal companion object {
        const val DEFAULT_BASE_URL = "https://sponsor.ajay.app/"
        private const val TAG = "SponsorBlock"

        fun hashPrefix(videoId: String): String =
            MessageDigest.getInstance("SHA-256").digest(videoId.toByteArray())
                .joinToString("") { "%02x".format(it) }
                .take(4)
    }
}
