package com.utube.feature.home

import com.utube.core.data.model.FeedPreviews
import com.utube.core.data.model.UserPreferences
import com.utube.core.extractor.ExtractorException
import com.utube.core.testing.FakeFeedPreviewPlayer
import com.utube.core.testing.FakeStreamRepository
import com.utube.core.testing.FakeUserPreferencesRepository
import com.utube.core.testing.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomePreviewTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val streams = FakeStreamRepository()
    private val player = FakeFeedPreviewPlayer()

    private fun viewModel(setting: FeedPreviews = FeedPreviews.WIFI) =
        HomePreviewViewModel(streams, FakeUserPreferencesRepository(UserPreferences(feedPreviews = setting)), player)

    @Test
    fun playsTheVideoTheFeedRestsOn_untilItMovesOn() = runTest(mainDispatcherRule.dispatcher) {
        val viewModel = viewModel()
        viewModel.rest("a")
        assertNull("not at once", viewModel.preview.value)

        advanceTimeBy(1_000)
        assertEquals("a", viewModel.preview.value?.videoId)
        assertEquals("a", player.playing)

        viewModel.rest(null)
        assertNull(viewModel.preview.value)
        assertNull(player.playing)
    }

    @Test
    fun scrollingPast_looksNothingUp() = runTest(mainDispatcherRule.dispatcher) {
        val viewModel = viewModel()
        listOf("a", "b", "c").forEach {
            viewModel.rest(it)
            advanceTimeBy(300)
        }
        advanceTimeBy(1_000)

        assertEquals(listOf("c"), streams.calls.map { it.first })
    }

    @Test
    fun settingAndNetwork_decide() = runTest(mainDispatcherRule.dispatcher) {
        fun plays(setting: FeedPreviews, metered: Boolean): Boolean {
            player.metered = metered
            val viewModel = viewModel(setting)
            viewModel.rest("a")
            testScheduler.advanceTimeBy(1_000)
            return (viewModel.preview.value != null).also { viewModel.release() }
        }

        assertEquals(true, plays(FeedPreviews.WIFI, metered = false))
        assertEquals(false, plays(FeedPreviews.WIFI, metered = true))
        assertEquals(true, plays(FeedPreviews.ALWAYS, metered = true))
        assertEquals(false, plays(FeedPreviews.OFF, metered = false))
    }

    @Test
    fun aFailure_leavesTheThumbnail_andTheNextOnePlays() = runTest(mainDispatcherRule.dispatcher) {
        streams.enqueue("a", ExtractorException.Network("offline"))
        val viewModel = viewModel()
        viewModel.rest("a")
        advanceTimeBy(1_000)
        assertNull(viewModel.preview.value)

        viewModel.rest("b")
        advanceTimeBy(1_000)
        assertEquals("b", viewModel.preview.value?.videoId)

        player.onError?.invoke()
        assertNull(viewModel.preview.value)
    }

    @Test
    fun leavingHome_freesThePlayer_andComingBackPlaysAgain() = runTest(mainDispatcherRule.dispatcher) {
        val viewModel = viewModel()
        viewModel.rest("a")
        advanceTimeBy(1_000)

        viewModel.release()
        assertNull(viewModel.preview.value)
        assertEquals(1, player.releases)

        viewModel.rest("a")
        advanceTimeBy(1_000)
        assertTrue(viewModel.preview.value != null)
    }

    @Test
    fun target_isTheTopmostWholeThumbnail_andStaysThroughSmallScrolls() {
        fun cards(scrolled: Int) = listOf("a", "b", "c").mapIndexed { i, id -> CardOnScreen(id, i * 400 - scrolled, i * 400 - scrolled + 240) }

        assertEquals("a", previewTarget(cards(0), 900, current = null))
        assertEquals("stays", "a", previewTarget(cards(60), 900, current = "a"))
        assertEquals("b", previewTarget(cards(60), 900, current = null))
        assertEquals("b", previewTarget(cards(120), 900, current = "a"))
        assertNull(previewTarget(cards(0), 200, current = null))
    }
}
