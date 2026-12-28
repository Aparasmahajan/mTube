package com.utube.feature.watch

import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.SavedStateHandle
import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.UnavailableReason
import com.utube.core.extractor.model.VideoSummary
import com.utube.core.testing.FakeFeedMemoryRepository
import com.utube.core.testing.FakeHistoryRepository
import com.utube.core.testing.FakePlaybackController
import com.utube.core.testing.FakeStreamRepository
import com.utube.core.testing.FakeUserPreferencesRepository
import com.utube.core.testing.MainDispatcherRule
import com.utube.core.testing.testResolvedVideo
import com.utube.core.testing.testVideoSummary
import com.utube.feature.watch.sheet.Corner
import com.utube.feature.watch.sheet.PlayerGeometry
import com.utube.feature.watch.sheet.PlayerSheetViewModel
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PlayerSheetViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val streams = FakeStreamRepository()
    private val playback = FakePlaybackController()
    private val history = FakeHistoryRepository()
    private val preferences = FakeUserPreferencesRepository()
    private val session = WatchSession()
    private val savedState = SavedStateHandle()
    private val memory = FakeFeedMemoryRepository()

    private fun viewModel() = PlayerSheetViewModel(savedState, playback, streams, history, preferences, session, memory)

    private fun related(id: String, vararg next: VideoSummary) = streams.enqueue(id, testResolvedVideo(id, next.toList()))

    private val PlayerSheetViewModel.video get() = state.value.sheet?.videoId

    @Test
    fun minimizeAndExpand_keepTheSameSheet() {
        val viewModel = viewModel()
        viewModel.open("a")
        val sheet = viewModel.state.value.sheet

        viewModel.minimize()
        assertFalse(viewModel.state.value.expanded)
        viewModel.open("a")

        assertTrue(viewModel.state.value.expanded)
        assertTrue(sheet === viewModel.state.value.sheet)
    }

    @Test
    fun openingAnotherVideo_pausesTheOneThatPlays() {
        playback.play(testResolvedVideo("a"))
        val viewModel = viewModel()
        assertEquals("already playing: floats", "a" to false, viewModel.video to viewModel.state.value.expanded)

        viewModel.open("b")

        assertEquals("b", viewModel.video)
        assertTrue(playback.isPaused)
    }

    @Test
    fun stoppedFromOutside_closesTheFloatingPlayerButNotAnOpenPage() {
        playback.play(testResolvedVideo("a"))
        val viewModel = viewModel()
        viewModel.expand()
        playback.stop()
        assertEquals("a", viewModel.video)

        playback.play(testResolvedVideo("a"))
        viewModel.minimize()
        playback.stop()
        assertNull(viewModel.video)
    }

    @Test
    fun ended_countsDownThenOpensTheNextVideo() = runTest(mainDispatcherRule.dispatcher) {
        related("a", testVideoSummary("short").copy(isShort = true), testVideoSummary("b"))
        val viewModel = viewModel()
        viewModel.open("a")
        viewModel.onWatched(true)

        playback.ended.emit("a")
        assertEquals("b", viewModel.upNext.value?.video?.id)
        assertEquals(5, viewModel.upNext.value?.seconds)
        advanceTimeBy(5_001)

        assertNull(viewModel.upNext.value)
        assertEquals("b" to true, viewModel.video to viewModel.state.value.expanded)
    }

    @Test
    fun cancelledCountdown_staysOnTheVideo() = runTest(mainDispatcherRule.dispatcher) {
        related("a", testVideoSummary("b"))
        val viewModel = viewModel()
        viewModel.open("a")
        viewModel.onWatched(true)
        playback.ended.emit("a")

        viewModel.cancelUpNext()
        advanceTimeBy(10_000)

        assertEquals("a", viewModel.video)
        assertNull(viewModel.upNext.value)
    }

    @Test
    fun inTheBackground_theNextVideoPlaysAtOnce() = runTest(mainDispatcherRule.dispatcher) {
        related("a", testVideoSummary("b"))
        playback.play(testResolvedVideo("a"))
        val viewModel = viewModel()

        playback.ended.emit("a")

        assertEquals("b", playback.playCalls.last().videoId)
        assertEquals("b", viewModel.video)
        assertEquals(listOf("b"), history.recorded.map { it.videoId })
    }

    @Test
    fun autoplay_passesOverWhatWasTurnedDown() = runTest(mainDispatcherRule.dispatcher) {
        memory.hideVideo("b")
        related("a", testVideoSummary("b"), testVideoSummary("c"))
        playback.play(testResolvedVideo("a"))
        val viewModel = viewModel()

        playback.ended.emit("a")
        advanceTimeBy(10_000)

        assertEquals("c", viewModel.video ?: playback.currentVideoId.value)
        assertEquals("c", playback.currentVideoId.value)
    }

    @Test
    fun autoplay_passesOverVideosThatNeedTheViewersAge() = runTest(mainDispatcherRule.dispatcher) {
        related("a", testVideoSummary("b"), testVideoSummary("c"))
        streams.enqueue("b", ExtractorException.ContentUnavailable(UnavailableReason.AGE_RESTRICTED, "18+"))
        playback.play(testResolvedVideo("a"))
        viewModel()

        playback.ended.emit("a")
        advanceTimeBy(10_000)

        assertEquals("c", playback.currentVideoId.value)
    }

    @Test
    fun autoplayOff_stopsAtTheEnd() = runTest(mainDispatcherRule.dispatcher) {
        preferences.setAutoplayNext(false)
        related("a", testVideoSummary("b"))
        playback.play(testResolvedVideo("a"))
        val viewModel = viewModel()

        playback.ended.emit("a")
        advanceTimeBy(10_000)

        assertEquals("a", viewModel.video)
    }

    @Test
    fun next_doesNotPingPongBetweenTwoVideos() {
        session.advance("a", "b")
        session.arrived("b")

        val b = testResolvedVideo("b", listOf(testVideoSummary("a"), testVideoSummary("c"))).details

        assertEquals("c", session.nextOf(b)?.id)
    }

    @Test
    fun onlyAnOpenPageIsRestored() {
        viewModel().open("a")
        assertEquals("a", viewModel().video)

        viewModel().minimize()
        assertNull(viewModel().video)
    }

    @Test
    fun geometry_goesFromTheTopOfThePageToACorner() {
        val geometry = PlayerGeometry(1000f, 2000f, top = 100f, videoHeight = 560f, miniWidth = 500f, margin = 20f, miniTop = 200f, miniBottom = 1800f)

        assertEquals(PlayerGeometry.Placement(0f, 100f, 1f), geometry.at(1f, Corner.BOTTOM_END, Offset.Zero))
        assertEquals(PlayerGeometry.Placement(480f, 1500f, 0.5f), geometry.at(0f, Corner.BOTTOM_END, Offset.Zero))
        assertEquals(Corner.TOP_START, geometry.nearest(Offset(100f, 300f)))
        assertTrue(geometry.isDismissed(Corner.BOTTOM_END, Offset(480f, 1700f)))
        assertFalse(geometry.isDismissed(Corner.TOP_END, Offset(480f, 1700f)))
    }
}
