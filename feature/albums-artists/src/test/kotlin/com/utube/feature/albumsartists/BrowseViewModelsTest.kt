package com.utube.feature.albumsartists

import androidx.lifecycle.SavedStateHandle
import com.utube.core.extractor.music.ArtistPage
import com.utube.core.extractor.music.WatchTarget
import com.utube.core.testing.FakeMusicController
import com.utube.core.testing.FakeMusicExtractor
import com.utube.core.testing.MainDispatcherRule
import com.utube.core.testing.testAlbumPage
import com.utube.feature.albumsartists.navigation.BROWSE_ID_ARG
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class BrowseViewModelsTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val music = FakeMusicExtractor()
    private val player = FakeMusicController()

    private fun handle(id: String) = SavedStateHandle(mapOf(BROWSE_ID_ARG to id))

    @Test
    fun album_playsInOrderFromTheTappedTrack() {
        music.albums["MPREb_album"] = testAlbumPage()
        val viewModel = AlbumViewModel(handle("MPREb_album"), music, player)

        viewModel.play(1)

        val state = player.state.value
        assertEquals(listOf("song0000001", "song0000002"), state.queue.map { it.videoId })
        assertEquals(1, state.currentIndex)
        assertEquals("Album", state.queue.first().album)
    }

    @Test
    fun album_shuffle() {
        music.albums["MPREb_album"] = testAlbumPage()
        val viewModel = AlbumViewModel(handle("MPREb_album"), music, player)

        viewModel.shuffle()

        assertTrue(player.state.value.shuffle)
    }

    @Test
    fun album_failureShowsError() {
        val viewModel = AlbumViewModel(handle("missing"), music, player)

        assertTrue(viewModel.state.value is PageState.Error)
    }

    @Test
    fun artist_radioPlaysTheArtistMix() {
        music.artists["UCartist"] = ArtistPage(
            browseId = "UCartist",
            name = "Artist",
            description = null,
            thumbnails = emptyList(),
            subscribersText = null,
            audienceText = null,
            shuffle = WatchTarget("v1", "RDAOartist"),
            radio = WatchTarget("v2", "RDEMartist"),
            sections = emptyList(),
        )
        val viewModel = ArtistViewModel(handle("UCartist"), music, player)

        viewModel.radio()
        viewModel.shuffle()

        assertEquals(listOf("RDEMartist" to "v2", "RDAOartist" to "v1"), player.queues)
    }
}
