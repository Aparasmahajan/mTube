package com.utube.core.integrations

import android.util.Log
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

data class VoteCounts(val likes: Long, val dislikes: Long)

/**
 * Return YouTube Dislike (https://returnyoutubedislike.com): dislike counts estimated from
 * archived data and extension users. The video id is sent in clear, so this is opt-out in settings.
 */
@Singleton
class ReturnDislikeClient internal constructor(
    private val client: OkHttpClient,
    private val baseUrl: HttpUrl,
) {
    @Inject
    constructor(client: OkHttpClient) : this(client, DEFAULT_BASE_URL.toHttpUrl())

    private val json = Json { ignoreUnknownKeys = true }

    /** Votes for [videoId], or null when the service has none or fails. */
    suspend fun votes(videoId: String): VoteCounts? = withContext(Dispatchers.IO) {
        runCatching {
            val url = baseUrl.newBuilder().addPathSegment("votes").addQueryParameter("videoId", videoId).build()
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val votes = json.decodeFromString<Votes>(response.body!!.string())
                VoteCounts(likes = votes.likes, dislikes = votes.dislikes)
            }
        }.onFailure { Log.w(TAG, "Dislike lookup failed for $videoId: $it") }.getOrNull()
    }

    @Serializable
    private data class Votes(val likes: Long = 0, val dislikes: Long = 0)

    internal companion object {
        const val DEFAULT_BASE_URL = "https://returnyoutubedislikeapi.com/"
        private const val TAG = "ReturnDislike"
    }
}
