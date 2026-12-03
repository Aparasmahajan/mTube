package com.utube.feature.musicplayer

import com.utube.core.player.music.RepeatMode
import com.utube.core.player.music.toTrack
import com.utube.core.testing.FakeMusicController
import com.utube.core.testing.MainDispatcherRule
import com.utube.core.testing.testSong
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class MusicPlayerViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val controller = FakeMusicController()

    @Test
    fun playNext_insertsAfterTheCurrentSongAndConfirms() = runTest {
        controller.play(listOf(testSong("song0000001").toTrack(), testSong("song0000002").toTrack()))
        val viewModel = MusicPlayerViewModel(controller)
        val message = async(start = CoroutineStart.UNDISPATCHED) { viewModel.messages.first() }

        viewModel.playNext(testSong("song0000009"))

        assertEquals(listOf("song0000001", "song0000009", "song0000002"), controller.state.value.queue.map { it.videoId })
        assertEquals(QueueMessage.PLAY_NEXT, message.await())
    }

    @Test
    fun repeatCycles() {
        val viewModel = MusicPlayerViewModel(controller)

        viewModel.cycleRepeat()
        assertEquals(RepeatMode.ALL, viewModel.state.value.repeat)
        viewModel.cycleRepeat()
        assertEquals(RepeatMode.ONE, viewModel.state.value.repeat)
    }
}
