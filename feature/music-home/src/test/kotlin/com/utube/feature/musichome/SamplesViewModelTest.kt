package com.utube.feature.musichome

import com.utube.core.extractor.ExtractorException
import com.utube.core.testing.FakeMusicController
import com.utube.core.testing.FakeSamplesRepository
import com.utube.core.testing.FakeShortsPlayers
import com.utube.core.testing.FakeStreamRepository
import com.utube.core.testing.MainDispatcherRule
import com.utube.core.testing.testSong
import com.utube.feature.musichome.samples.SamplesViewModel
import com.utube.feature.musichome.samples.samplePart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SamplesViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val samples = FakeSamplesRepository()
    private val streams = FakeStreamRepository()
    private val players = FakeShortsPlayers()
    private val controller = FakeMusicController()

    private fun viewModel() = SamplesViewModel(samples, streams, players, controller).apply { onScreenStarted() }

    private val SamplesViewModel.ids get() = uiState.value.samples.map { it.videoId }

    @Test
    fun theSampleOnScreenPlays_theNextIsReady_andMoreAreFetchedNearTheEnd() {
        samples.answers += listOf("a", "b").map(::testSong)
        samples.answers += listOf("b", "c").map(::testSong)
        val viewModel = viewModel()

        viewModel.onShown("a")

        assertEquals("a", players.playing)
        assertEquals(setOf("a", "b"), viewModel.uiState.value.players.keys)
        assertEquals(listOf("a", "b", "c"), viewModel.ids)
        assertEquals(listOf("a"), samples.shown)

        viewModel.onShown("b")
        assertEquals("b", players.playing)
        assertEquals("b wasn't loaded twice", listOf("a", "b", "c"), players.prepared)
    }

    @Test
    fun leavingTheTab_freesThePlayers_andReturningPlaysAgain() {
        samples.answers += listOf(testSong("a"))
        val viewModel = viewModel()
        viewModel.onShown("a")

        viewModel.onScreenStopped()
        assertNull(players.playing)
        assertTrue(viewModel.uiState.value.players.isEmpty())

        viewModel.onScreenStarted()
        assertEquals("a", players.playing)
    }

    @Test
    fun aVideoThatCantPlay_isLookedUpOnceMore() {
        samples.answers += listOf(testSong("a"))
        val viewModel = viewModel()
        viewModel.onShown("a")

        players.onError?.invoke("a")
        assertEquals(listOf("a" to false, "a" to true), streams.calls)
        assertTrue(viewModel.uiState.value.failed.isEmpty())

        players.onError?.invoke("a")
        assertEquals(setOf("a"), viewModel.uiState.value.failed)
    }

    @Test
    fun playingTheSong_startsItsRadio() {
        samples.answers += listOf("a", "b").map(::testSong)
        val viewModel = viewModel()
        viewModel.onShown("a")

        viewModel.playSong(testSong("a"))
        assertEquals("a", controller.state.value.current?.videoId)

        // The phone was locked and unlocked.
        viewModel.onScreenStopped()
        viewModel.onScreenStarted()
        assertNull("the song isn't interrupted", players.playing)

        viewModel.onShown("b")
        assertEquals("b", players.playing)
    }

    @Test
    fun offline_showsTheError_andRetryLoads() {
        samples.error = ExtractorException.Network("offline")
        val viewModel = viewModel()
        assertTrue(viewModel.uiState.value.error is ExtractorException.Network)

        samples.error = null
        samples.answers += listOf(testSong("a"))
        viewModel.load()
        assertEquals(listOf("a"), viewModel.ids)
        assertNull(viewModel.uiState.value.error)
    }

    @Test
    fun aSample_isHalfAMinuteFromTheMiddle() {
        assertEquals(60_000L..90_000L, samplePart(200))
        assertNull("too short to cut", samplePart(45))
        assertNull(samplePart(null))
    }
}
