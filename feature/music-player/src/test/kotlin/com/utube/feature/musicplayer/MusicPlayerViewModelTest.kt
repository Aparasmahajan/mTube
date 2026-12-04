package com.utube.feature.musicplayer

import com.utube.core.player.music.RepeatMode
import com.utube.core.player.music.toTrack
import com.utube.core.download.DownloadState
import com.utube.core.testing.FakeDownloadManager
import com.utube.core.testing.FakeMusicController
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

    @Test
    fun playNext_insertsAfterTheCurrentSongAndConfirms() = runTest {
        controller.play(listOf(testSong("song0000001").toTrack(), testSong("song0000002").toTrack()))
        val viewModel = MusicPlayerViewModel(controller, downloads)
        val message = async(start = CoroutineStart.UNDISPATCHED) { viewModel.messages.first() }

        viewModel.playNext(testSong("song0000009"))

        assertEquals(listOf("song0000001", "song0000009", "song0000002"), controller.state.value.queue.map { it.videoId })
        assertEquals(QueueMessage.PLAY_NEXT, message.await())
    }

    @Test
    fun repeatCycles() {
        val viewModel = MusicPlayerViewModel(controller, downloads)

        viewModel.cycleRepeat()
        assertEquals(RepeatMode.ALL, viewModel.state.value.repeat)
        viewModel.cycleRepeat()
        assertEquals(RepeatMode.ONE, viewModel.state.value.repeat)
    }

    @Test
    fun downloadingTheCurrentSong_followsItsState() {
        controller.play(listOf(testSong("song0000001").toTrack(), testSong("song0000002").toTrack()))
        val viewModel = MusicPlayerViewModel(controller, downloads)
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
        val viewModel = MusicPlayerViewModel(controller, downloads)
        val message = async(start = CoroutineStart.UNDISPATCHED) { viewModel.messages.first() }

        viewModel.download(testSong("song0000005"))

        assertEquals(listOf("song0000005"), downloads.songs.map { it.videoId })
        assertEquals(QueueMessage.DOWNLOADING, message.await())
    }
}
