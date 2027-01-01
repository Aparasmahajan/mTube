package com.utube.feature.albumsartists

import androidx.lifecycle.SavedStateHandle
import com.utube.core.download.DownloadState
import com.utube.core.extractor.music.ArtistPage
import com.utube.core.extractor.music.MusicItem
import com.utube.core.extractor.music.MusicPlaylistPage
import com.utube.core.extractor.music.TrackPage
import com.utube.core.extractor.music.WatchTarget
import com.utube.core.testing.FakeAccountRepository
import com.utube.core.testing.FakeDownloadManager
import com.utube.core.testing.FakeMusicController
import com.utube.core.testing.FakeMusicExtractor
import com.utube.core.testing.FakeMusicLibraryRepository
import com.utube.core.testing.FakeUserPreferencesRepository
import com.utube.core.testing.MainDispatcherRule
import com.utube.core.testing.testAlbumPage
import com.utube.core.testing.testDownload
import com.utube.core.testing.testProfile
import com.utube.core.testing.testSong
import com.utube.feature.albumsartists.navigation.BROWSE_ID_ARG
import com.utube.feature.albumsartists.navigation.LIST_ID_ARG
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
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
    private val library = FakeMusicLibraryRepository()

    private fun handle(id: String) = SavedStateHandle(mapOf(BROWSE_ID_ARG to id))

    @Test
    fun album_playsInOrderFromTheTappedTrack() {
        music.albums["MPREb_album"] = testAlbumPage()
        val viewModel = AlbumViewModel(handle("MPREb_album"), music, player, downloads, library)

        viewModel.play(1)

        val state = player.state.value
        assertEquals(listOf("song0000001", "song0000002"), state.queue.map { it.videoId })
        assertEquals(1, state.currentIndex)
        assertEquals("Album", state.queue.first().album)
    }

    @Test
    fun album_shuffle() {
        music.albums["MPREb_album"] = testAlbumPage()
        val viewModel = AlbumViewModel(handle("MPREb_album"), music, player, downloads, library)

        viewModel.shuffle()

        assertTrue(player.state.value.shuffle)
    }

    @Test
    fun album_failureShowsError() {
        val viewModel = AlbumViewModel(handle("missing"), music, player, downloads, library)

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
        val viewModel = ArtistViewModel(handle("UCartist"), music, player, library)

        viewModel.radio()
        viewModel.shuffle()

        assertEquals(listOf("RDEMartist" to "v2", "RDAOartist" to "v1"), player.queues)
    }

    @Test
    fun album_downloadAllSavesEveryTrack_andReportsProgress() {
        music.albums["MPREb_album"] = testAlbumPage()
        val viewModel = AlbumViewModel(handle("MPREb_album"), music, player, downloads, library)
        val collector = CoroutineScope(mainDispatcherRule.dispatcher).launch { viewModel.download.collect {} }

        viewModel.downloadAll()

        assertEquals(listOf("song0000001", "song0000002"), downloads.songs.map { it.videoId })
        assertEquals("Album", downloads.songs.first().album)
        assertEquals("in a folder of their own", setOf<String?>("Album"), downloads.folders.values.toSet())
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
        val viewModel = MusicPlaylistViewModel(handle("VLPLlist"), music, player, downloads, library)

        viewModel.downloadAll()

        assertEquals(listOf("song0000001", "song0000002"), downloads.songs.map { it.videoId })
    }

    @Test
    fun downloads_playSavedSongsOnly_fromTheTappedOne() {
        downloads.all.value = listOf(
            testDownload("song0000001", path = "/m/1.m4a").copy(height = null),
            testDownload("song0000002", DownloadState.RUNNING, path = null).copy(height = null),
            testDownload("song0000003", path = "/m/3.m4a").copy(height = null, artworkPath = "/m/3.jpg"),
            testDownload("video000001"),
        )
        val viewModel = MusicDownloadsViewModel(downloads, player)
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

    @Test
    fun anAlbum_canBeKeptInTheLibrary() {
        music.albums["MPREb_album"] = testAlbumPage()
        val viewModel = AlbumViewModel(handle("MPREb_album"), music, player, downloads, library)
        val collector = CoroutineScope(mainDispatcherRule.dispatcher).launch { viewModel.isSaved.collect {} }

        viewModel.toggleSaved()
        assertTrue(viewModel.isSaved.value)
        assertEquals("Album", library.saved.value.single().title)

        viewModel.toggleSaved()
        assertTrue(library.saved.value.isEmpty())
        collector.cancel()
    }

    @Test
    fun likedSongs_playInOrder_andCanBeTakenOut() {
        library.likedSongs.value = listOf(testSong("song0000001"), testSong("song0000002"))
        val viewModel = SongListViewModel(SavedStateHandle(mapOf(LIST_ID_ARG to SongListId.LIKED)), library, player, downloads)
        val collector = CoroutineScope(mainDispatcherRule.dispatcher).launch { viewModel.state.collect {} }

        viewModel.play(1)
        assertEquals("song0000002", player.state.value.current?.videoId)

        viewModel.remove(testSong("song0000001"))
        assertEquals(listOf("song0000002"), viewModel.state.value.songs.map { it.videoId })
        collector.cancel()
    }

    @Test
    fun aPhonePlaylist_downloadsIntoAFolderOfItsName() {
        library.likedSongs.value = listOf(testSong("song0000001"), testSong("song0000002"))
        val viewModel = SongListViewModel(SavedStateHandle(mapOf(LIST_ID_ARG to SongListId.LIKED)), library, player, downloads)
        val scope = CoroutineScope(mainDispatcherRule.dispatcher)
        val collectors = listOf(scope.launch { viewModel.state.collect {} }, scope.launch { viewModel.download.collect {} })

        viewModel.downloadAll("Liked songs")

        assertEquals(mapOf<String, String?>("song0000001" to "Liked songs", "song0000002" to "Liked songs"), downloads.folders)
        assertEquals(CollectionDownload(total = 2, saved = 0, inProgress = 2), viewModel.download.value)
        collectors.forEach { it.cancel() }
    }

    @Test
    fun library_showsTheAccountsOwn_withoutWhatsSavedHere() {
        val accounts = FakeAccountRepository()
        val here = MusicItem.Album("MPREb_here", "Zebra", emptyList(), "2020", emptyList(), "Album")
        val there = MusicItem.Album("MPREb_there", "Apple", emptyList(), "2021", emptyList(), "Album")
        library.saved.value = listOf(here)
        music.accountItems = listOf(here, there)
        val viewModel = MusicLibraryViewModel(library, music, accounts, FakeUserPreferencesRepository())
        val collector = CoroutineScope(mainDispatcherRule.dispatcher).launch { viewModel.state.collect {} }
        assertTrue("signed out", viewModel.state.value.account.isEmpty())

        accounts.activate(testProfile())
        assertEquals(listOf(there), viewModel.state.value.account)

        library.saved.value = listOf(here, there)
        viewModel.setSort(LibrarySort.NAME)
        assertEquals(listOf("Apple", "Zebra"), viewModel.state.value.saved.map { it.title })
        collector.cancel()
    }
}
