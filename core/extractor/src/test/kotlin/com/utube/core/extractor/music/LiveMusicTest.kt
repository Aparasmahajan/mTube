package com.utube.core.extractor.music

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/** Hits the real YouTube Music API; run with `-PliveTests=true`. */
class LiveMusicTest {

    private val extractor = InnerTubeMusicExtractor(InnerTubeMusicClient(OkHttpClient(), Dispatchers.IO)) { null }

    @Before
    fun onlyWhenEnabled() = assumeTrue("live tests disabled", System.getProperty("utube.liveTests") == "true")

    @Test
    fun homeSearchAlbumArtistAndRadio() = runBlocking {
        val home = extractor.home()
        assertTrue(home.sections.isNotEmpty())
        // Continuations only work with the visitor id from the first response.
        home.continuation?.let { assertTrue(extractor.homeMore(it).sections.isNotEmpty()) }

        val songs = extractor.search("daft punk", MusicSearchFilter.SONGS)
        val song = songs.sections.first().items.first() as MusicItem.Song
        assertNotNull(song.durationSeconds)
        assertTrue(extractor.searchMore(checkNotNull(songs.continuation)).sections.first().items.isNotEmpty())

        val album = extractor.album(checkNotNull(song.album).id)
        assertTrue(album.tracks.isNotEmpty())

        val artist = extractor.artist(checkNotNull(song.artists.first().id))
        assertTrue(artist.sections.isNotEmpty())

        val radio = extractor.queue(song.videoId, null)
        assertTrue(radio.tracks.size > 10)
        assertTrue(extractor.queueMore(checkNotNull(radio.continuation)).tracks.isNotEmpty())

        val filter = radio.filters.first { !it.isSelected }
        assertTrue(extractor.queue(null, filter.playlistId, filter.params).tracks.size > 10)

        val playlists = extractor.search("daft punk", MusicSearchFilter.PLAYLISTS)
        val playlist = playlists.sections.first().items.first() as MusicItem.Playlist
        assertTrue(extractor.playlist(playlist.browseId).tracks.isNotEmpty())
    }

    @Test
    fun moodsAndExplore() = runBlocking {
        val chips = extractor.home().chips
        assertTrue(extractor.home(chips.first { it.title == "Workout" }.params).sections.isNotEmpty())

        val explore = extractor.explore()
        assertTrue(explore.sections.isNotEmpty())
        (explore.links.map { it.target } + explore.moods.first().target).forEach { target ->
            assertTrue("$target", extractor.shelves(target).sections.isNotEmpty())
        }
    }
}
