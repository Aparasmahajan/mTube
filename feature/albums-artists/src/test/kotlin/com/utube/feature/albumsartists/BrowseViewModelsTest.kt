package com.utube.feature.albumsartists

import androidx.lifecycle.SavedStateHandle
import com.utube.core.extractor.music.ArtistPage
import com.utube.core.extractor.music.WatchTarget
import com.utube.core.download.DownloadState
import com.utube.core.extractor.music.MusicPlaylistPage
import com.utube.core.extractor.music.TrackPage
import com.utube.core.testing.FakeDownloadManager
import com.utube.core.testing.FakeMusicController
import com.utube.core.testing.FakeMusicExtractor
import com.utube.core.testing.MainDispatcherRule
import com.utube.core.testing.testAlbumPage
import com.utube.core.testing.testDownload
import com.utube.core.testing.testSong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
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
    private val downloads = FakeDownloadManager()

    private fun handle(id: String) = SavedStateHandle(mapOf(BROWSE_ID_ARG to id))

    @Test
    fun album_playsInOrderFromTheTappedTrack() {
        music.albums["MPREb_album"] = testAlbumPage()
        val viewModel = AlbumViewModel(handle("MPREb_album"), music, player, downloads)

        viewModel.play(1)

        val state = player.state.value
        assertEquals(listOf("song0000001", "song0000002"), state.queue.map { it.videoId })
        assertEquals(1, state.currentIndex)
        assertEquals("Album", state.queue.first().album)
    }

    @Test
    fun album_shuffle() {
        music.albums["MPREb_album"] = testAlbumPage()
        val viewModel = AlbumViewModel(handle("MPREb_album"), music, player, downloads)

        viewModel.shuffle()

        assertTrue(player.state.value.shuffle)
    }

    @Test
    fun album_failureShowsError() {
        val viewModel = AlbumViewModel(handle("missing"), music, player, downloads)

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

    @Test
    fun album_downloadAllSavesEveryTrack_andReportsProgress() {
        music.albums["MPREb_album"] = testAlbumPage()
        val viewModel = AlbumViewModel(handle("MPREb_album"), music, player, downloads)
        val collector = CoroutineScope(mainDispatcherRule.dispatcher).launch { viewModel.download.collect {} }

        viewModel.downloadAll()

        assertEquals(listOf("song0000001", "song0000002"), downloads.songs.map { it.videoId })
        assertEquals("Album", downloads.songs.first().album)
        assertEquals(CollectionDownload(total = 2, saved = 0, inProgress = 2), viewModel.download.value)

        downloads.all.value = listOf(testDownload("song0000001"), testDownload("song0000002"))
        assertTrue(viewModel.download.value.isComplete)
        collector.cancel()
    }

    @Test
    fun playlist_downloadAllFetchesTheRemainingPagesFirst() {
        music.playlists["VLPLlist"] = MusicPlaylistPage(
            browseId = "VLPLlist",
            title = "Playlist",
            author = null,
            subtitle = null,
            summary = null,
            description = null,
            thumbnails = emptyList(),
            tracks = listOf(testSong("song0000001")),
            continuation = "more",
        )
        music.playlistMorePage = TrackPage(listOf(testSong("song0000002")), null)
        val viewModel = MusicPlaylistViewModel(handle("VLPLlist"), music, player, downloads)

        viewModel.downloadAll()

        assertEquals(listOf("song0000001", "song0000002"), downloads.songs.map { it.videoId })
    }

    @Test
    fun library_playsSavedSongsOnly_fromTheTappedOne() {
        downloads.all.value = listOf(
            testDownload("song0000001", path = "/m/1.m4a").copy(height = null),
            testDownload("song0000002", DownloadState.RUNNING, path = null).copy(height = null),
            testDownload("song0000003", path = "/m/3.m4a").copy(height = null, artworkPath = "/m/3.jpg"),
            testDownload("video000001"),
        )
        val viewModel = MusicLibraryViewModel(downloads, player)
        val collector = CoroutineScope(mainDispatcherRule.dispatcher).launch { viewModel.state.collect {} }

        assertEquals(listOf("song0000001", "song0000002", "song0000003"), viewModel.state.value.downloads.map { it.videoId })
        viewModel.play(viewModel.state.value.downloads[2])

        val queue = player.state.value.queue
        assertEquals(listOf("song0000001", "song0000003"), queue.map { it.videoId })
        assertEquals(1, player.state.value.currentIndex)
        assertEquals("file:///m/3.jpg", queue[1].artworkUrl)

        viewModel.remove("song0000001")
        assertEquals(listOf("song0000001"), downloads.deleted)
        collector.cancel()
    }
}
