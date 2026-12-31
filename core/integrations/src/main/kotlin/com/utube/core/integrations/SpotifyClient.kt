package com.utube.core.integrations

import com.utube.core.network.UserAgents
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

data class SpotifyTrack(val title: String, val artists: String, val durationSeconds: Int?)

/** A public playlist or album; [isCutOff] when Spotify may have left the end of it out. */
data class SpotifyList(val name: String, val tracks: List<SpotifyTrack>, val isCutOff: Boolean)

/**
 * Reads public Spotify playlists and albums from the page Spotify makes for embedding them in websites,
 * which carries the songs as JSON. That needs no key or sign-in, but lists at most the first 100 songs.
 */
@Singleton
class SpotifyClient internal constructor(
    private val client: OkHttpClient,
    private val baseUrl: HttpUrl,
) {
    @Inject
    constructor(client: OkHttpClient) : this(client, "https://open.spotify.com/".toHttpUrl())

    /** Null when there's no such list, or it's private. Throws [IOException] when that can't be told. */
    suspend fun list(link: Link): SpotifyList? = withContext(Dispatchers.IO) {
        val url = baseUrl.newBuilder().addPathSegment("embed").addPathSegment(link.kind).addPathSegment(link.id).build()
        val request = Request.Builder().url(url).header("User-Agent", UserAgents.DESKTOP).build()
        val page = client.newCall(request).execute().use { response ->
            if (response.code == 404) return@withContext null
            if (!response.isSuccessful) throw IOException("Spotify HTTP ${response.code}")
            response.body?.string() ?: throw IOException("Spotify returned no body")
        }
        val json = DATA.find(page)?.groupValues?.get(1)?.let { runCatching { Json.parseToJsonElement(it) }.getOrNull() }
        val props = json["props"]["pageProps"] ?: throw IOException("Unexpected Spotify page")
        // A missing list comes as an ordinary page (HTTP 200) that says so.
        if (props["status"].long == 404L) return@withContext null
        val entity = props["state"]["data"]["entity"] ?: throw IOException("Unexpected Spotify page")
        val rows = entity["trackList"] as? JsonArray ?: throw IOException("Unexpected Spotify page")
        SpotifyList(
            name = entity["name"].text ?: entity["title"].text.orEmpty(),
            tracks = rows.filter { it["entityType"].text != "episode" }.mapNotNull { row ->
                SpotifyTrack(
                    title = row["title"].text ?: return@mapNotNull null,
                    artists = row["subtitle"].text.orEmpty(),
                    durationSeconds = row["duration"].long?.let { (it / 1000).toInt() },
                )
            },
            isCutOff = rows.size >= MAX_TRACKS,
        )
    }

    /** A playlist or album on Spotify. */
    data class Link(val kind: String, val id: String)

    companion object {
        private const val MAX_TRACKS = 100
        private val DATA = Regex("""<script id="__NEXT_DATA__"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
        private val LINK = Regex("""(?:open\.spotify\.com/(?:[\w-]+/)*?|spotify:)(playlist|album)[/:]([A-Za-z0-9]{22})(?![A-Za-z0-9])""")

        /** The playlist or album [text] links to, if any. */
        fun parseLink(text: String): Link? = LINK.find(text)?.let { Link(it.groupValues[1], it.groupValues[2]) }

        private operator fun JsonElement?.get(key: String): JsonElement? = (this as? JsonObject)?.get(key)
        private val JsonElement?.long: Long? get() = (this as? JsonPrimitive)?.longOrNull

        /** Names are joined with non-breaking spaces. */
        private val JsonElement?.text: String? get() = (this as? JsonPrimitive)?.contentOrNull?.replace('\u00a0', ' ')?.trim()?.ifEmpty { null }
    }
}
