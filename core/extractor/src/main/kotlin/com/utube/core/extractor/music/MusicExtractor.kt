package com.utube.core.extractor.music

import com.utube.core.extractor.ExtractorException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.put

/** YouTube Music catalogue: home, search, albums, artists, playlists and radio queues. */
interface MusicExtractor {
    suspend fun home(): MusicHomePage

    suspend fun homeMore(continuation: String): MusicHomePage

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
     * [videoId] when no playlist is given.
     */
    suspend fun queue(videoId: String?, playlistId: String?): QueuePage

    suspend fun queueMore(continuation: String): QueuePage

    /** YouTube Music's (unsynced) lyrics for [videoId], or null when it has none. */
    suspend fun lyrics(videoId: String): MusicLyrics?

    /** How loud [videoId] is against YouTube's reference level (dB), for volume normalization. */
    suspend fun loudnessDb(videoId: String): Double?
}

internal class InnerTubeMusicExtractor @Inject constructor(
    private val client: InnerTubeMusicClient,
) : MusicExtractor {

    override suspend fun home() = parse { MusicParser.home(client.post("browse") { put("browseId", "FEmusic_home") }) }

    override suspend fun homeMore(continuation: String) =
        parse { MusicParser.homeContinuation(client.post("browse", queryContinuation = continuation)) }

    override suspend fun suggestions(query: String) =
        parse { MusicParser.suggestions(client.post("music/get_search_suggestions") { put("input", query) }) }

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
        val id = if (browseId.startsWith("VL")) browseId else "VL$browseId"
        return parse { MusicParser.playlist(client.post("browse") { put("browseId", id) }, id) }
    }

    override suspend fun playlistMore(continuation: String) =
        parse { MusicParser.playlistContinuation(client.post("browse", queryContinuation = continuation)) }

    override suspend fun queue(videoId: String?, playlistId: String?): QueuePage {
        require(videoId != null || playlistId != null) { "A queue needs a song or a playlist" }
        return parse {
            MusicParser.queue(
                client.post("next") {
                    videoId?.let { put("videoId", it) }
                    put("playlistId", playlistId ?: radioPlaylistId(videoId!!))
                    put("isAudioOnly", true)
                },
            )
        }
    }

    override suspend fun queueMore(continuation: String) = parse {
        MusicParser.queueContinuation(
            client.post("next") {
                put("continuation", continuation)
                put("isAudioOnly", true)
            },
        )
    }

    override suspend fun lyrics(videoId: String): MusicLyrics? {
        val browseId = queue(videoId, null).lyricsBrowseId ?: return null
        return parse { MusicParser.lyrics(client.post("browse") { put("browseId", browseId) }) }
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
    }
