package com.utube.feature.musicplayer

import com.utube.core.player.music.MusicSleepTimer
import com.utube.core.player.music.RepeatMode
import com.utube.core.player.music.toTrack
import com.utube.core.download.DownloadState
import com.utube.core.testing.FakeDownloadManager
import com.utube.core.testing.FakeMusicController
import com.utube.core.testing.FakeMusicLibraryRepository
import com.utube.core.testing.MainDispatcherRule
import com.utube.core.testing.testSong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class MusicPlayerViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val controller = FakeMusicController()
    private val downloads = FakeDownloadManager()
    private val library = FakeMusicLibraryRepository()

    @Test
    fun playNext_insertsAfterTheCurrentSongAndConfirms() = runTest {
        controller.play(listOf(testSong("song0000001").toTrack(), testSong("song0000002").toTrack()))
        val viewModel = MusicPlayerViewModel(controller, downloads, library)
        val message = async(start = CoroutineStart.UNDISPATCHED) { viewModel.messages.first() }

        viewModel.playNext(testSong("song0000009"))

        assertEquals(listOf("song0000001", "song0000009", "song0000002"), controller.state.value.queue.map { it.videoId })
        assertEquals(QueueMessage.PLAY_NEXT, message.await())
    }

    @Test
    fun repeatCycles() {
        val viewModel = MusicPlayerViewModel(controller, downloads, library)

        viewModel.cycleRepeat()
        assertEquals(RepeatMode.ALL, viewModel.state.value.repeat)
        viewModel.cycleRepeat()
        assertEquals(RepeatMode.ONE, viewModel.state.value.repeat)
    }

    @Test
    fun downloadingTheCurrentSong_followsItsState() {
        controller.play(listOf(testSong("song0000001").toTrack(), testSong("song0000002").toTrack()))
        val viewModel = MusicPlayerViewModel(controller, downloads, library)
        val collector = CoroutineScope(mainDispatcherRule.dispatcher).launch { viewModel.currentDownload.collect {} }
        assertNull(viewModel.currentDownload.value)

        viewModel.downloadCurrent()

        assertEquals(listOf("song0000001"), downloads.songs.map { it.videoId })
        assertEquals(DownloadState.QUEUED, viewModel.currentDownload.value?.state)

        controller.next()
        assertNull("the next song isn't downloaded", viewModel.currentDownload.value)

        controller.previous()
        viewModel.removeCurrentDownload()
        assertEquals(listOf("song0000001"), downloads.deleted)
        assertNull(viewModel.currentDownload.value)
        collector.cancel()
    }

    @Test
    fun downloadFromTheMenu_confirms() = runTest {
        val viewModel = MusicPlayerViewModel(controller, downloads, library)
        val message = async(start = CoroutineStart.UNDISPATCHED) { viewModel.messages.first() }

        viewModel.download(testSong("song0000005"))

        assertEquals(listOf("song0000005"), downloads.songs.map { it.videoId })
        assertEquals("a song on its own gets no folder", null, downloads.folders["song0000005"])
        assertEquals(QueueMessage.DOWNLOADING, message.await())
    }

    @Test
    fun like_andUnlike() = runTest {
        val viewModel = MusicPlayerViewModel(controller, downloads, library)
        controller.play(listOf(testSong("song0000001").toTrack()))

        viewModel.toggleCurrentLike()
        assertEquals(listOf("song0000001"), library.likedSongs.value.map { it.videoId })
        assertEquals("Artist", library.likedSongs.value.single().artists.single().name)

        viewModel.toggleCurrentLike()
        assertEquals(0, library.likedSongs.value.size)
    }

    @Test
    fun dislike_goesOnToTheNextSong_andCanBeTakenBack() = runTest {
        val viewModel = MusicPlayerViewModel(controller, downloads, library)
        controller.play(listOf(testSong("song0000001").toTrack(), testSong("song0000002").toTrack()))
        viewModel.toggleCurrentLike()
        val message = async(start = CoroutineStart.UNDISPATCHED) { viewModel.messages.first { it == QueueMessage.DISLIKED } }

        viewModel.toggleCurrentDislike()

        assertEquals(QueueMessage.DISLIKED, message.await())
        assertEquals("song0000002", controller.state.value.current?.videoId)
        assertEquals(setOf("song0000001"), library.dislikedIds.value)
        assertEquals("no longer liked", 0, library.likedSongs.value.size)

        controller.previous()
        viewModel.toggleCurrentDislike()
        assertEquals(emptySet<String>(), library.dislikedIds.value)
        assertEquals("stays", "song0000001", controller.state.value.current?.videoId)
    }

    @Test
    fun theQueue_canBeKept_andCleared() = runTest {
        val viewModel = MusicPlayerViewModel(controller, downloads, library)
        controller.play(listOf("song0000001", "song0000002", "song0000001").map { testSong(it).toTrack() })

        viewModel.saveQueue("Tonight")
        val playlist = library.playlists.first().single()
        assertEquals("Tonight", playlist.name)
        assertEquals("each once", listOf("song0000001", "song0000002"), library.playlistSongs(playlist.id).first().map { it.videoId })

        viewModel.clearUpNext()
        assertEquals(listOf("song0000001"), controller.state.value.queue.map { it.videoId })
    }

    @Test
    fun save_toANewPlaylist_andOutAgain() = runTest {
        val viewModel = MusicPlayerViewModel(controller, downloads, library)
        val collector = CoroutineScope(mainDispatcherRule.dispatcher).launch { viewModel.saving.collect {} }
        viewModel.saveToPlaylist(testSong("song0000001"))

        viewModel.saveToNewPlaylist("Mine")

        val playlist = viewModel.saving.value!!.playlists.single()
        assertEquals("Mine", playlist.name)
        assertEquals(setOf(playlist.id), viewModel.saving.value!!.containing)

        viewModel.setInPlaylist(playlist.id, false)
        assertEquals(emptySet<Long>(), viewModel.saving.value!!.containing)

        viewModel.doneSaving()
        assertNull(viewModel.saving.value)
        collector.cancel()
    }

    @Test
    fun sleepTimer_canBeExtended() {
        val viewModel = MusicPlayerViewModel(controller, downloads, library)

        viewModel.sleepAfter(10)
        viewModel.extendSleep()

        assertEquals(MusicSleepTimer.At(15 * 60_000L), controller.state.value.sleepTimer)
    }

    @Test
    fun queueRows_tellRepeatedSongsApart() {
        val a = testSong("song0000001").toTrack()
        val b = testSong("song0000002").toTrack()

        assertEquals(listOf("song0000001#1", "song0000002#1", "song0000001#2"), listOf(a, b, a).toRows().map { it.key })
    }
}
