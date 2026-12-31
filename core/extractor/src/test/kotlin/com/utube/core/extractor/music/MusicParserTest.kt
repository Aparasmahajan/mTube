package com.utube.core.extractor.music

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Parses trimmed real `WEB_REMIX` responses (captured 2026-12-02) from test resources. */
class MusicParserTest {

    private fun fixture(name: String): JsonElement =
        Json.parseToJsonElement(checkNotNull(javaClass.getResourceAsStream("/music/$name.json")).bufferedReader().readText())

    @Test
    fun home_hasShelvesAndAContinuation() {
        val page = MusicParser.home(fixture("home"))

        assertTrue(page.sections.isNotEmpty())
        val first = page.sections.first()
        assertNotNull(first.title)
        val playlist = first.items.first() as MusicItem.Playlist
        assertTrue(playlist.browseId.startsWith("VL"))
        assertTrue(playlist.thumbnails.isNotEmpty())
        assertNotNull(page.continuation)

        val more = MusicParser.homeContinuation(fixture("home2"))
        assertTrue(more.sections.isNotEmpty())
        assertTrue(more.sections.all { it.items.isNotEmpty() })
    }

    /** Written after the shape of YouTube Music's other grids: no account was at hand to capture one from. */
    @Test
    fun accountLibrary_isAGrid_withoutItsNewPlaylistButton() {
        fun tile(title: String, endpoint: String) =
            """{"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"$title","navigationEndpoint":{$endpoint}}]},"navigationEndpoint":{$endpoint}}}"""
        fun page(id: String, type: String) =
            """"browseEndpoint":{"browseId":"$id","browseEndpointContextSupportedConfigs":{"browseEndpointContextMusicConfig":{"pageType":"$type"}}}"""
        val json = """{"contents":{"singleColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[
            {"gridRenderer":{"items":[${tile("New playlist", "\"createPlaylistEndpoint\":{}")},
            ${tile("Mine", page("VLPLmine", "MUSIC_PAGE_TYPE_PLAYLIST"))},${tile("Discovery", page("MPREb_disc", "MUSIC_PAGE_TYPE_ALBUM"))}],
            "continuations":[{"nextContinuationData":{"continuation":"more"}}]}}]}}}}]}}}"""

        val library = MusicParser.library(Json.parseToJsonElement(json))

        assertEquals(listOf("Mine", "Discovery"), library.items.map { it.title })
        assertTrue(library.items.first() is MusicItem.Playlist)
        assertTrue(library.items.last() is MusicItem.Album)
        assertEquals("more", library.continuation)
    }

    @Test
    fun home_hasMoodChips() {
        val chips = MusicParser.home(fixture("home_chips")).chips

        assertEquals(listOf("Podcasts", "Workout", "Commute"), chips.take(3).map { it.title })
        assertEquals("every chip asks for something else", chips.size, chips.map { it.params }.distinct().size)
    }

    @Test
    fun explore_hasLinksMoodsAndShelves() {
        val page = MusicParser.explore(fixture("explore"))

        assertEquals(listOf("New releases", "Charts"), page.links.map { it.title })
        assertEquals(listOf("Chill", "Commute"), page.moods.map { it.title })
        assertNotNull(page.moods.first().target.params)
        assertNotNull(page.moods.first().color)
        val shelves = page.sections.associateBy { it.title }
        assertTrue(checkNotNull(shelves["New albums & singles"]).items.all { it is MusicItem.Album })
        assertTrue(checkNotNull(shelves["Trending"]).isSongList)
        assertTrue("episodes play like songs", checkNotNull(shelves["Popular episodes"]).items.all { it is MusicItem.Song })
        assertFalse("moods are tiles, not a shelf", "Moods & genres" in shelves)
    }

    @Test
    fun podcast_isAPlaylistOfEpisodes() {
        val show = MusicParser.podcast(fixture("podcast"), "MPSPshow")

        assertEquals("ABC World News Tonight with David Muir Full Episodes", show.title)
        assertEquals("ABC News", show.author)
        assertEquals(3, show.tracks.size)
        val episode = show.tracks.first()
        assertEquals("ao6GvxfdZi0", episode.videoId)
        assertTrue("it says how long it is: ${episode.playsText}", checkNotNull(episode.playsText).startsWith("19 min"))
        assertEquals("the episodes name their show", AlbumRef("MPSPshow", show.title), episode.album)
        assertTrue(episode.isEpisode)
        assertNotNull(show.continuation)

        val more = MusicParser.podcastContinuation(fixture("podcast_more"), AlbumRef("MPSPshow", show.title))
        assertEquals(listOf("PFzL2QIP_Jc", "J0oPaYsbdA4"), more.tracks.map { it.videoId })
        assertTrue(more.tracks.all { it.isEpisode })
    }

    @Test
    fun podcastSearch_findsShows() {
        val shows = MusicParser.search(fixture("search_podcasts"), filtered = true).sections.flatMap { it.items }

        assertEquals(listOf("Court of History", "Dark History"), shows.map { it.title })
        assertTrue(shows.all { it is MusicItem.Playlist && it.browseId.startsWith(PODCAST_ID_PREFIX) })
    }

    @Test
    fun anExploreEpisode_leadsToItsShow() {
        val episodes = checkNotNull(MusicParser.explore(fixture("explore")).sections.find { it.title == "Popular episodes" }).items

        assertTrue(episodes.filterIsInstance<MusicItem.Song>().all { it.isEpisode })
    }

    @Test
    fun related_hasSongsPlaylistsAndArtists() {
        val shelves = MusicParser.related(fixture("related")).associateBy { it.title }

        assertTrue(checkNotNull(shelves["You might also like"]).items.all { it is MusicItem.Song })
        assertTrue(checkNotNull(shelves["Recommended playlists"]).items.all { it is MusicItem.Playlist })
        assertTrue(checkNotNull(shelves["Similar artists"]).items.all { it is MusicItem.Artist })
    }

    @Test
    fun moodAndNewReleases_areShelvesWithATitle() {
        val mood = MusicParser.shelves(fixture("mood"))
        assertEquals("Chill", mood.title)
        assertEquals("Coffee shop blends", mood.sections.first().title)
        assertTrue(mood.sections.all { it.items.single() is MusicItem.Playlist })

        val releases = MusicParser.shelves(fixture("new_releases"))
        assertEquals("New releases", releases.title)
        assertEquals("the grid without a title counts too", listOf(null, "Albums & singles", "Music videos"), releases.sections.map { it.title })
    }

    @Test
    fun radio_canBeSteered() {
        val filters = MusicParser.queue(fixture("next_filters")).filters

        assertEquals(listOf("All", "Popular", "Discover"), filters.take(3).map { it.title })
        assertEquals("All", filters.single { it.isSelected }.title)
        assertEquals("each is a radio of its own", filters.size, filters.map { it.playlistId to it.params }.distinct().size)
        assertTrue("an album's queue can't", MusicParser.queue(fixture("next")).filters.isEmpty())
    }

    @Test
    fun songSearch_readsArtistsAlbumDurationAndPlays() {
        val page = MusicParser.search(fixture("search_songs"), filtered = true)

        val song = page.sections.single().items.first() as MusicItem.Song
        assertEquals("khnokW3Mw24", song.videoId)
        assertEquals("Instant Crush (feat. Julian Casablancas)", song.title)
        assertEquals(listOf("Daft Punk", "Julian Casablancas"), song.artists.map { it.name })
        assertEquals("UCRr1xG_2WIDs18a6cIiCxeA", song.artists.first().id)
        assertEquals(AlbumRef("MPREb_K8qWMWVqXGi", "Random Access Memories"), song.album)
        assertEquals(5 * 60 + 38, song.durationSeconds)
        assertEquals("1.2B plays", song.playsText)
        assertFalse(song.isVideo)
        assertNotNull(page.continuation)

        val more = MusicParser.searchContinuation(fixture("s2"))
        assertTrue(more.sections.single().items.all { it is MusicItem.Song })
    }

    @Test
    fun fullSearch_startsWithTheTopResultCard() {
        val page = MusicParser.search(fixture("search_all"), filtered = false)

        val top = page.sections.first().items.first() as MusicItem.Artist
        assertEquals("Daft Punk", top.title)
        assertEquals("UCRr1xG_2WIDs18a6cIiCxeA", top.browseId)
        assertNull(page.continuation)
    }

    @Test
    fun artistSearch_dropsTheTypeLabel() {
        val artist = MusicParser.search(fixture("search_artists"), filtered = true).sections.single().items.first() as MusicItem.Artist

        assertEquals("Daft Punk", artist.title)
        assertEquals("66.3M monthly audience", artist.subtitle)
    }

    @Test
    fun suggestions_haveQueriesAndItems() {
        val suggestions = MusicParser.suggestions(fixture("sugg"))

        assertEquals("daft punk", suggestions.queries.first())
        assertTrue(suggestions.items.first() is MusicItem.Artist)
    }

    @Test
    fun album_fillsTracksFromTheHeader() {
        val album = MusicParser.album(fixture("album"), "MPREb_K8qWMWVqXGi")

        assertEquals("Random Access Memories", album.title)
        assertEquals("2013", album.year)
        assertEquals(listOf("Daft Punk"), album.artists.map { it.name })
        assertEquals("OLAK5uy_kNhM2yaBTOVwrcZJepB1C9P3-n5_Sfy5c", album.playlistId)
        val first = album.tracks.first()
        assertEquals("Give Life Back to Music", first.title)
        assertEquals(4 * 60 + 36, first.durationSeconds)
        assertEquals("MPREb_K8qWMWVqXGi", first.album?.id)
        assertTrue("album art stands in for track thumbnails", first.thumbnails.isNotEmpty())
        assertTrue(album.sections.isNotEmpty())
    }

    @Test
    fun artist_hasHeaderButtonsAndShelves() {
        val artist = MusicParser.artist(fixture("artist"), "UCRr1xG_2WIDs18a6cIiCxeA")

        assertEquals("Daft Punk", artist.name)
        assertEquals("7.23M", artist.subscribersText)
        assertEquals("66.3M monthly audience", artist.audienceText)
        assertEquals("RDEMni3jl65KF37F9JYsJM8DGg", artist.radio?.playlistId)
        assertEquals("RDAOni3jl65KF37F9JYsJM8DGg", artist.shuffle?.playlistId)
        val top = artist.sections.first()
        assertEquals("Top songs", top.title)
        assertTrue(top.isSongList)
        assertTrue(artist.sections.any { section -> section.items.any { it is MusicItem.Album } })
    }

    @Test
    fun playlist_readsHeaderAndTracks() {
        val playlist = MusicParser.playlist(fixture("playlist"), "VLRDCLAK5uy_mFsmTeYZAVTX0sgiyO5h3Xag07yo5uXM4")

        assertEquals("Bollywood Sangeet", playlist.title)
        assertEquals("97 songs • 5 hours, 23 minutes", playlist.summary)
        val first = playlist.tracks.first()
        assertEquals("frIxzllegWg", first.videoId)
        assertEquals(listOf("Arijit Singh", "Sunidhi Chauhan"), first.artists.map { it.name })
    }

    @Test
    fun queue_isARadioWithContinuationAndLyricsTab() {
        val queue = MusicParser.queue(fixture("next"))

        assertEquals("RDAMVMkhnokW3Mw24", queue.playlistId)
        val starboy = queue.tracks[1]
        assertEquals("3_g2un5M350", starboy.videoId)
        assertEquals(listOf("The Weeknd"), starboy.artists.map { it.name })
        assertEquals("Starboy", starboy.album?.name)
        assertEquals(3 * 60 + 51, starboy.durationSeconds)
        assertNotNull(queue.continuation)
        assertEquals("MPLYt_K8qWMWVqXGi-5", queue.lyricsBrowseId)

        val more = MusicParser.queueContinuation(fixture("next2"))
        assertTrue(more.tracks.isNotEmpty())
        assertNotNull(more.continuation)
    }

    @Test
    fun durations() {
        assertEquals(338, MusicParser.parseDuration("5:38"))
        assertEquals(3723, MusicParser.parseDuration("1:02:03"))
        assertNull(MusicParser.parseDuration("2013"))
        assertNull(MusicParser.parseDuration("1.2B plays"))
    }

    @Test
    fun lyrics_readsTextAndSource() {
        val lyrics = checkNotNull(MusicParser.lyrics(fixture("lyrics")))

        assertEquals("First placeholder line\nSecond placeholder line\n\nThird line after a break", lyrics.text)
        assertEquals("Musixmatch", lyrics.source)
        assertNull(MusicParser.lyrics(fixture("lyrics_none")))
    }

    @Test
    fun loudness_readsTheAudioConfig() {
        val player = Json.parseToJsonElement("""{"playerConfig":{"audioConfig":{"loudnessDb":5.27,"perceptualLoudnessDb":-8.73}}}""")

        assertEquals(5.27, MusicParser.loudnessDb(player)!!, 0.001)
        assertNull(MusicParser.loudnessDb(Json.parseToJsonElement("""{"playabilityStatus":{"status":"ERROR"}}""")))
    }
}
