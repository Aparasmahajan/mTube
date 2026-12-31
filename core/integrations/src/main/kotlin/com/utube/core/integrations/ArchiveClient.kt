package com.utube.core.integrations

import com.utube.core.network.UserAgents
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Lossless and 320 kbps music from the Internet Archive. Only from its netlabels, which share their own
 * releases: anyone can upload to the other collections, and what's marked as free there often isn't.
 */
@Singleton
class ArchiveClient internal constructor(
    private val client: OkHttpClient,
    private val baseUrl: HttpUrl,
) {
    @Inject
    constructor(client: OkHttpClient) : this(client, "https://archive.org/".toHttpUrl())

    /** Everything good enough on the releases of [artist]; what fits the song is for the caller to tell. */
    suspend fun tracks(artist: String): List<FreeTrack> = withContext(Dispatchers.IO) {
        val name = artist.replace(Regex("""["\\]"""), " ").trim()
        if (name.isEmpty()) return@withContext emptyList()
        val search = baseUrl.newBuilder().addPathSegment("advancedsearch.php")
            .addQueryParameter("q", """creator:("$name") AND collection:$COLLECTION AND format:($FORMATS)""")
            .addQueryParameter("fl[]", "identifier")
            .addQueryParameter("sort[]", "downloads desc")
            .addQueryParameter("rows", "$MAX_RELEASES")
            .addQueryParameter("output", "json")
            .build()
        val found = get(search)["response"]["docs"] as? JsonArray ?: throw IOException("Unexpected answer from the Internet Archive")
        coroutineScope {
            found.mapNotNull { it["identifier"].text }.map { id -> async { release(id) } }.awaitAll().flatten()
        }
    }

    private fun release(id: String): List<FreeTrack> {
        val release = get(baseUrl.newBuilder().addPathSegment("metadata").addPathSegment(id).build())
        if (release["metadata"]["access-restricted-item"].text == "true") return emptyList()
        val creator = release["metadata"]["creator"].let { (it as? JsonArray)?.joinToString(", ") { name -> name.text.orEmpty() } ?: it.text }
        return (release["files"] as? JsonArray).orEmpty().mapNotNull { file ->
            val name = file["name"].text ?: return@mapNotNull null
            FreeTrack(
                title = file["title"].text ?: return@mapNotNull null,
                artists = file["creator"].text ?: file["artist"].text ?: creator.orEmpty(),
                durationSeconds = file["length"].text?.let(::seconds),
                url = baseUrl.newBuilder().addPathSegment("download").addPathSegment(id).addPathSegments(name).build().toString(),
                quality = QUALITIES[file["format"].text] ?: return@mapNotNull null,
                source = "Internet Archive",
                page = baseUrl.newBuilder().addPathSegment("details").addPathSegment(id).build().toString(),
                canSave = true,
            )
        }
    }

    private fun get(url: HttpUrl): JsonElement {
        val request = Request.Builder().url(url).header("User-Agent", UserAgents.DESKTOP).build()
        val body = client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Internet Archive HTTP ${response.code}")
            response.body?.string() ?: throw IOException("The Internet Archive returned no body")
        }
        return try {
            Json.parseToJsonElement(body)
        } catch (e: IllegalArgumentException) {
            throw IOException("Unexpected answer from the Internet Archive", e)
        }
    }

    internal companion object {
        const val COLLECTION = "netlabels"
        const val FORMATS = "\"24bit Flac\" OR Flac OR \"320Kbps MP3\""
        const val MAX_RELEASES = 6
        val QUALITIES = mapOf("24bit Flac" to FreeQuality.FLAC_24, "Flac" to FreeQuality.FLAC, "320Kbps MP3" to FreeQuality.MP3_320)

        /** "168.83", "02:48" or "1:02:48". */
        fun seconds(length: String): Int? =
            length.split(":").map { it.toDoubleOrNull() ?: return null }.fold(0.0) { all, part -> all * 60 + part }.toInt().takeIf { it > 0 }
    }
}

internal operator fun JsonElement?.get(key: String): JsonElement? = (this as? JsonObject)?.get(key)
internal val JsonElement?.text: String? get() = (this as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
