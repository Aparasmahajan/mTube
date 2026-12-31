package com.utube.core.extractor.music

import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.account.YouTubeCredentials
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.add
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * YouTube Music catalogue: home, search, albums, artists, playlists and radio queues.
 *
 * With a signed-in profile ([MusicAccount]), what YouTube Music suggests is that profile's: Home,
 * its mixes and playlists, radios, related songs and search suggestions. Once the sign-in has
 * expired they're a visitor's again, and [MusicHomePage.isSignInExpired] says so.
 */
interface MusicExtractor {
    /** Home, or with [params] from one of its chips, the shelves for that mood. */
    suspend fun home(params: String? = null): MusicHomePage

    suspend fun homeMore(continuation: String): MusicHomePage

    /** New releases, trending songs, and moods and genres. */
    suspend fun explore(): ExplorePage

    /** A page of shelves that a "More" button, a mood or an Explore link leads to. */
    suspend fun shelves(target: BrowseTarget): ShelvesPage

    suspend fun suggestions(query: String): MusicSuggestions

    suspend fun search(query: String, filter: MusicSearchFilter = MusicSearchFilter.ALL): MusicSearchPage

    suspend fun searchMore(continuation: String): MusicSearchPage

    suspend fun album(browseId: String): AlbumPage

    suspend fun artist(browseId: String): ArtistPage

    /** [browseId] with or without the `VL` prefix. */
    suspend fun playlist(browseId: String): MusicPlaylistPage

    suspend fun playlistMore(continuation: String): TrackPage

    /**
     * The queue YouTube Music would play: a playlist from [playlistId], or the endless radio for
     * [videoId] when no playlist is given. [params] come with a [QueueFilter].
     */
    suspend fun queue(videoId: String?, playlistId: String?, params: String? = null): QueuePage

    suspend fun queueMore(continuation: String): QueuePage

    /** What's known about each of [videoIds], in their order; null for one that's gone. */
    suspend fun songs(videoIds: List<String>): List<MusicItem.Song?>

    /** What the player's Related tab shows for a song: similar songs, playlists and artists. */
    suspend fun related(videoId: String): List<MusicSection>

    /** YouTube Music's (unsynced) lyrics for [videoId], or null when it has none. */
    suspend fun lyrics(videoId: String): MusicLyrics?

    /**
     * What the signed-in profile keeps on YouTube Music: its playlists (Liked music among them), albums
     * and artists. Empty as a visitor, and once the sign-in has expired.
     */
    suspend fun accountLibrary(): List<MusicItem>

    /** How loud [videoId] is against YouTube's reference level (dB), for volume normalization. */
    suspend fun loudnessDb(videoId: String): Double?
}

internal class InnerTubeMusicExtractor @Inject constructor(
    private val client: InnerTubeMusicClient,
    private val account: MusicAccount,
) : MusicExtractor {

    override suspend fun home(params: String?): MusicHomePage {
        val credentials = account.credentials() ?: return home(params, null)
        return try {
            home(params, credentials)
        } catch (e: ExtractorException.SignedOut) {
            home(params, null).copy(isSignInExpired = true)
        }
    }

    private suspend fun home(params: String?, credentials: YouTubeCredentials?) = parse {
        MusicParser.home(
            client.post("browse", credentials = credentials) {
                put("browseId", "FEmusic_home")
                params?.let { put("params", it) }
            },
        )
    }

    /** Runs [block] as the active profile. An expired sign-in doesn't stop the music: it's asked again as a visitor. */
    private suspend fun <T> personal(block: suspend (YouTubeCredentials?) -> T): T {
        val credentials = account.credentials() ?: return block(null)
        return try {
            block(credentials)
        } catch (e: ExtractorException.SignedOut) {
            block(null)
        }
    }

    override suspend fun explore() = parse { MusicParser.explore(client.post("browse") { put("browseId", "FEmusic_explore") }) }

    override suspend fun shelves(target: BrowseTarget) = personal { credentials ->
        parse {
            MusicParser.shelves(
                client.post("browse", credentials = credentials) {
                    put("browseId", target.browseId)
                    target.params?.let { put("params", it) }
                },
            )
        }
    }

    override suspend fun homeMore(continuation: String) = personal { credentials ->
        parse { MusicParser.homeContinuation(client.post("browse", continuation, credentials)) }
    }

    override suspend fun suggestions(query: String) = personal { credentials ->
        parse { MusicParser.suggestions(client.post("music/get_search_suggestions", credentials = credentials) { put("input", query) }) }
    }

    override suspend fun search(query: String, filter: MusicSearchFilter) = parse {
        val json = client.post("search") {
            put("query", query)
            filter.params?.let { put("params", it) }
        }
        MusicParser.search(json, filtered = filter != MusicSearchFilter.ALL)
    }

    override suspend fun searchMore(continuation: String) =
        parse { MusicParser.searchContinuation(client.post("search", queryContinuation = continuation)) }

    override suspend fun album(browseId: String) =
        parse { MusicParser.album(client.post("browse") { put("browseId", browseId) }, browseId) }

    override suspend fun artist(browseId: String) =
        parse { MusicParser.artist(client.post("browse") { put("browseId", browseId) }, browseId) }

    override suspend fun playlist(browseId: String): MusicPlaylistPage {
        if (browseId.startsWith(PODCAST_ID_PREFIX)) {
            return parse {
                val page = MusicParser.podcast(client.post("browse") { put("browseId", browseId) }, browseId)
                page.copy(continuation = page.continuation?.let { podcastToken(it, page.title, browseId) })
            }
        }
        val id = if (browseId.startsWith("VL")) browseId else "VL$browseId"
        return personal { credentials ->
            parse { MusicParser.playlist(client.post("browse", credentials = credentials) { put("browseId", id) }, id) }
        }
    }

    override suspend fun playlistMore(continuation: String): TrackPage {
        // A show's token carries the show, which the episodes on later pages don't name.
        val (token, id, name) = continuation.split(PODCAST_TOKEN_SEPARATOR, limit = 3).takeIf { it.size == 3 }
            ?: return personal { credentials ->
                parse { MusicParser.playlistContinuation(client.post("browse", continuation, credentials)) }
            }
        return parse {
            val page = MusicParser.podcastContinuation(client.post("browse", queryContinuation = token), AlbumRef(id, name))
            page.copy(continuation = page.continuation?.let { podcastToken(it, name, id) })
        }
    }

    private fun podcastToken(token: String, name: String, id: String) = listOf(token, id, name).joinToString(PODCAST_TOKEN_SEPARATOR)

    override suspend fun related(videoId: String): List<MusicSection> = personal { credentials ->
        val browseId = queue(videoId, null, null, credentials).relatedBrowseId ?: return@personal emptyList()
        parse { MusicParser.related(client.post("browse", credentials = credentials) { put("browseId", browseId) }) }
    }

    override suspend fun queue(videoId: String?, playlistId: String?, params: String?): QueuePage =
        personal { credentials -> queue(videoId, playlistId, params, credentials) }

    private suspend fun queue(videoId: String?, playlistId: String?, params: String?, credentials: YouTubeCredentials?): QueuePage {
        require(videoId != null || playlistId != null) { "A queue needs a song or a playlist" }
        return parse {
            MusicParser.queue(
                client.post("next", credentials = credentials) {
                    videoId?.let { put("videoId", it) }
                    put("playlistId", playlistId ?: radioPlaylistId(videoId!!))
                    params?.let { put("params", it) }
                    put("isAudioOnly", true)
                },
            )
        }
    }

    override suspend fun queueMore(continuation: String) = personal { credentials ->
        parse {
            MusicParser.queueContinuation(
                client.post("next", credentials = credentials) {
                    put("continuation", continuation)
                    put("isAudioOnly", true)
                },
            )
        }
    }

    override suspend fun songs(videoIds: List<String>): List<MusicItem.Song?> = videoIds.chunked(SONGS_AT_ONCE).flatMap { songsAtOnce(it) }

    /** One song that's gone fails the whole request, so then each half is asked for by itself. */
    private suspend fun songsAtOnce(ids: List<String>): List<MusicItem.Song?> {
        val found = try {
            parse { MusicParser.songs(client.post("music/get_queue") { putJsonArray("videoIds") { ids.forEach { add(it) } } }) }
        } catch (e: ExtractorException.Network) {
            if (e.httpCode != 404 && e.httpCode != 400) throw e
            if (ids.size == 1) return listOf(null)
            return ids.chunked((ids.size + 1) / 2).flatMap { songsAtOnce(it) }
        }
        if (found.size == ids.size) return found
        val byId = found.associateBy { it.videoId }
        return ids.map { byId[it] }
    }

    override suspend fun lyrics(videoId: String): MusicLyrics? {
        // The same for everyone, so there's no need to say who's asking.
        val browseId = queue(videoId, null, null, credentials = null).lyricsBrowseId ?: return null
        return parse { MusicParser.lyrics(client.post("browse") { put("browseId", browseId) }) }
    }

    override suspend fun accountLibrary(): List<MusicItem> {
        val credentials = account.credentials() ?: return emptyList()
        return try {
            coroutineScope { LIBRARY_PAGES.map { async { libraryPage(it, credentials) } }.awaitAll() }.flatten().distinct()
        } catch (e: ExtractorException.SignedOut) {
            emptyList()
        }
    }

    private suspend fun libraryPage(browseId: String, credentials: YouTubeCredentials): List<MusicItem> {
        var page = parse { MusicParser.library(client.post("browse", credentials = credentials) { put("browseId", browseId) }) }
        val items = page.items.toMutableList()
        repeat(MAX_LIBRARY_PAGES) {
            val token = page.continuation ?: return items
            page = parse { MusicParser.libraryContinuation(client.post("browse", token, credentials)) }
            items += page.items
        }
        return items
    }

    override suspend fun loudnessDb(videoId: String): Double? =
        parse { MusicParser.loudnessDb(client.post("player") { put("videoId", videoId) }) }

    private inline fun <T> parse(block: () -> T): T = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: ExtractorException) {
        throw e
    } catch (e: Exception) {
        throw ExtractorException.ParsingFailed("Unexpected YouTube Music response: ${e.message}", e)
    }
}

/** Playlists, albums, and the artists subscribed to. */
private val LIBRARY_PAGES = listOf("FEmusic_liked_playlists", "FEmusic_liked_albums", "FEmusic_library_corpus_artists")
private const val MAX_LIBRARY_PAGES = 20

private const val SONGS_AT_ONCE = 50

private const val PODCAST_TOKEN_SEPARATOR = "\n"

/** The "song radio" YouTube Music starts from a single song. */
fun radioPlaylistId(videoId: String) = "RDAMVM$videoId"

/** Search filter params, as YouTube Music's own chips send them. */
private val MusicSearchFilter.params: String?
    get() = when (this) {
        MusicSearchFilter.ALL -> null
        MusicSearchFilter.SONGS -> "EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D"
        MusicSearchFilter.VIDEOS -> "EgWKAQIQAWoKEAkQBRAKEAMQBA%3D%3D"
        MusicSearchFilter.ALBUMS -> "EgWKAQIYAWoKEAkQBRAKEAMQBA%3D%3D"
        MusicSearchFilter.ARTISTS -> "EgWKAQIgAWoKEAkQBRAKEAMQBA%3D%3D"
        MusicSearchFilter.PLAYLISTS -> "EgeKAQQoAEABagoQCRAFEAoQAxAE"
        MusicSearchFilter.PODCASTS -> "EgWKAQJQAWoKEAkQBRAKEAMQBA%3D%3D"
    }
