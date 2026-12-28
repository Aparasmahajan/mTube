package com.utube.feature.library

import androidx.lifecycle.SavedStateHandle
import com.utube.core.data.model.Playlist
import com.utube.core.data.model.SavedVideo
import com.utube.core.extractor.model.Comment
import com.utube.core.extractor.model.CommentPage
import com.utube.core.extractor.model.TextFormat
import com.utube.core.testing.FakeCommentsRepository
import com.utube.core.testing.FakeFeedMemoryRepository
import com.utube.core.testing.FakeHistoryRepository
import com.utube.core.testing.FakePlaylistRepository
import com.utube.core.testing.FakeUserPreferencesRepository
import com.utube.core.testing.MainDispatcherRule
import com.utube.feature.library.navigation.PLAYLIST_ID_ARG
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelsTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val history = FakeHistoryRepository()
    private val playlists = FakePlaylistRepository()
    private val prefs = FakeUserPreferencesRepository()
    private fun video(id: String) = SavedVideo(id, "Video $id", "Channel", null, null, 60)

    @Test
    fun library_showsHistoryAndCreatesPlaylists() = runTest {
        history.record(video("aaaaaaaaaaa"))
        val viewModel = LibraryViewModel(history, playlists)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.recent.collect {} }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.playlistList.collect {} }

        viewModel.createPlaylist("Music")
        viewModel.createPlaylist("  ")

        assertEquals(listOf("aaaaaaaaaaa"), viewModel.recent.value?.map { it.video.videoId })
        assertEquals(listOf("Watch later", "Liked videos", "Music"), viewModel.playlistList.value.map { it.name })
    }

    @Test
    fun cardButtons_likeAndUnlike_andLoadComments() = runTest {
        val comment = Comment("1", "@a", null, emptyList(), "Nice", TextFormat.PLAIN, 1, null, false, false, false, false, 0, null)
        val comments = FakeCommentsRepository().apply { pages["aaaaaaaaaaa"] = CommentPage(listOf(comment), null) }
        val viewModel = LibraryActionsViewModel(history, playlists, FakeFeedMemoryRepository(), comments)

        viewModel.toggleLike(video("aaaaaaaaaaa"))
        assertEquals(setOf("aaaaaaaaaaa"), viewModel.likedIds.value)
        viewModel.toggleLike(video("aaaaaaaaaaa"))
        assertEquals(emptySet<String>(), viewModel.likedIds.value)

        viewModel.loadComments("aaaaaaaaaaa")
        assertEquals(listOf(comment), viewModel.comments.value.comments)
    }

    @Test
    fun history_removeClearAndPause() = runTest {
        history.record(video("aaaaaaaaaaa"))
        history.record(video("bbbbbbbbbbb"))
        val viewModel = HistoryViewModel(history, prefs)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.entries.collect {} }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.isPaused.collect {} }

        viewModel.remove("aaaaaaaaaaa")
        assertEquals(listOf("bbbbbbbbbbb"), viewModel.entries.value?.map { it.video.videoId })

        viewModel.setPaused(true)
        assertTrue(viewModel.isPaused.value)

        viewModel.clear()
        assertEquals(emptyList<Any>(), viewModel.entries.value)
    }

    @Test
    fun playlist_removesItemsButWatchLaterCantBeDeleted() = runTest {
        playlists.add(Playlist.WATCH_LATER_ID, video("aaaaaaaaaaa"))
        playlists.add(Playlist.WATCH_LATER_ID, video("bbbbbbbbbbb"))
        val viewModel = PlaylistViewModel(SavedStateHandle(mapOf(PLAYLIST_ID_ARG to Playlist.WATCH_LATER_ID)), playlists)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.items.collect {} }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.playlist.collect {} }

        viewModel.remove("aaaaaaaaaaa")
        viewModel.delete()

        assertEquals(listOf("bbbbbbbbbbb"), viewModel.items.value?.map { it.video.videoId })
        assertTrue(viewModel.playlist.value?.isWatchLater == true)
    }
}
