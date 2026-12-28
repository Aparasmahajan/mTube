package com.utube.feature.shorts

import androidx.lifecycle.SavedStateHandle
import com.utube.core.data.model.Playlist
import com.utube.core.data.model.SpeedRange
import com.utube.core.data.model.UserPreferences
import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.UnavailableReason
import com.utube.core.extractor.model.VideoLink
import com.utube.core.testing.FakeCommentsRepository
import com.utube.core.testing.FakeFeedMemoryRepository
import com.utube.core.testing.FakeHistoryRepository
import com.utube.core.testing.FakePlaylistRepository
import com.utube.core.testing.FakeShortsPlayers
import com.utube.core.testing.FakeShortsRepository
import com.utube.core.testing.FakeStreamRepository
import com.utube.core.testing.FakeSubscriptionRepository
import com.utube.core.testing.FakeUserPreferencesRepository
import com.utube.core.testing.MainDispatcherRule
import com.utube.core.testing.testVideoSummary
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ShortsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val shorts = FakeShortsRepository()
    private val streams = FakeStreamRepository()
    private val players = FakeShortsPlayers()
    private val history = FakeHistoryRepository()
    private val memory = FakeFeedMemoryRepository()
    private val playlists = FakePlaylistRepository()
    private val subscriptions = FakeSubscriptionRepository()
    private val preferences = FakeUserPreferencesRepository()

    private fun viewModel(first: String? = null) = ShortsViewModel(
        SavedStateHandle(if (first != null) mapOf(VIDEO_ID_ARG to first) else emptyMap()),
        shorts, streams, players, history, memory, playlists, subscriptions, FakeCommentsRepository(), preferences,
    )

    private fun feed(vararg ids: String) = ids.map { testVideoSummary(it).copy(isShort = true) }

    private val ShortsViewModel.ids get() = (uiState.value as ShortsUiState.Ready).shorts.map { it.id }

    @Test
    fun theShortOnScreenPlays_andTheNextIsReady() {
        shorts.answers.add(feed("a", "b", "c", "d", "e", "f", "g"))
        val viewModel = viewModel()
        viewModel.onScreenStarted()

        viewModel.onShortShown("a")
        assertEquals("a", players.playing)
        assertEquals(setOf("a", "b"), players.loaded.keys)
        assertEquals("c is looked up ahead", listOf("a", "b", "c"), streams.calls.map { it.first })

        viewModel.onShortShown("b")
        assertEquals("b", players.playing)
        assertEquals(setOf("b", "c"), players.loaded.keys)
        assertEquals("b wasn't loaded twice", listOf("a", "b", "c"), players.prepared)
        assertEquals(setOf("a", "b"), memory.shown.keys)
    }

    @Test
    fun aLinkedFullVideo_isShownWithItsShort() {
        shorts.answers.add(feed("a", "b"))
        shorts.fullVideos["a"] = VideoLink("full", "The whole thing")
        val viewModel = viewModel()
        viewModel.onScreenStarted()

        viewModel.onShortShown("a")
        viewModel.onShortShown("b")

        assertEquals(mapOf("a" to VideoLink("full", "The whole thing")), viewModel.loaded.value.fullVideos)
    }

    @Test
    fun nearTheEnd_moreShortsAreAdded_withoutRepeats() {
        shorts.answers.add(feed("a", "b"))
        shorts.moreAnswers.add(feed("b", "c"))
        val viewModel = viewModel()
        viewModel.onScreenStarted()

        viewModel.onShortShown("a")

        assertEquals(listOf("a", "b", "c"), viewModel.ids)
    }

    @Test
    fun leavingTheScreen_freesThePlayers_andReturningPlaysAgain() {
        shorts.answers.add(feed("a", "b"))
        val viewModel = viewModel()
        viewModel.onScreenStarted()
        viewModel.onShortShown("a")

        viewModel.onScreenStopped()
        assertNull(players.playing)
        assertTrue(viewModel.loaded.value.players.isEmpty())

        viewModel.onScreenStarted()
        assertEquals("a", players.playing)
    }

    @Test
    fun openedForOneShort_startsWithIt_evenWhenTheFeedFails() {
        shorts.answers.add(feed("b", "a"))
        assertEquals(listOf("a", "b"), viewModel(first = "a").ids)

        shorts.answers.add(ExtractorException.Network("offline"))
        assertEquals(listOf("x"), viewModel(first = "x").ids)
    }

    @Test
    fun brokenStreams_areLookedUpAgainOnce() {
        shorts.answers.add(feed("a"))
        val viewModel = viewModel()
        viewModel.onScreenStarted()
        viewModel.onShortShown("a")

        players.onError?.invoke("a")
        assertEquals(listOf("a" to false, "a" to true), streams.calls)
        assertEquals("a", players.playing)

        players.onError?.invoke("a")
        assertEquals(2, streams.calls.size)
        assertTrue("a" in viewModel.loaded.value.failed)
    }

    @Test
    fun aShortThatCantBePlayed_doesNotStopTheNextOne() {
        shorts.answers.add(feed("a", "b"))
        streams.enqueue("a", ExtractorException.Network("gone"))
        val viewModel = viewModel()
        viewModel.onScreenStarted()

        viewModel.onShortShown("a")

        assertTrue("a" in viewModel.loaded.value.failed)
        assertEquals(setOf("b"), players.loaded.keys)
    }

    @Test
    fun aPickedSpeed_isUsedAtOnce_andKeptForNextTime() {
        shorts.answers.add(feed("a", "b"))
        val viewModel = viewModel()
        viewModel.onScreenStarted()
        viewModel.onShortShown("a")
        assertEquals(1f, players.speed)

        viewModel.setSpeed(1.5f)
        assertEquals(1.5f, players.speed)
        viewModel.onShortShown("b")
        assertEquals(1.5f, players.speed)
        assertEquals("other videos keep theirs", 1f, preferences.preferences.value.playbackSpeed)

        players.speed = 1f
        shorts.answers.add(feed("a"))
        assertEquals(1.5f, viewModel().speed.value.current)
        assertEquals(1.5f, players.speed)
    }

    @Test
    fun aSpeedNoLongerOffered_movesToTheNearest_andNeverLosesItsSound() {
        preferences.preferences.value = UserPreferences(shortsSpeed = 10f, speedRange = SpeedRange(max = 10f))
        val speed = viewModel().speed.value
        assertEquals(8f, speed.current)
        assertEquals(8f, speed.offered.last())
    }

    @Test
    fun aShortThatNeedsTheViewersAge_isToldApart() {
        shorts.answers.add(feed("a", "b"))
        streams.enqueue("a", ExtractorException.ContentUnavailable(UnavailableReason.AGE_RESTRICTED, "18+"))
        streams.enqueue("b", ExtractorException.Network("gone"))
        val viewModel = viewModel()
        viewModel.onScreenStarted()

        viewModel.onShortShown("a")

        assertEquals(setOf("a", "b"), viewModel.loaded.value.failed)
        assertEquals(setOf("a"), viewModel.loaded.value.ageRestricted)
    }

    @Test
    fun likesAndSubscriptions_areKept() {
        shorts.answers.add(feed("a"))
        val viewModel = viewModel()
        viewModel.onScreenStarted()
        viewModel.onShortShown("a")

        viewModel.like("a")
        viewModel.like("a")
        assertEquals(setOf("a"), viewModel.likedIds.value)
        viewModel.toggleLike("a")
        assertTrue(playlists.contents.value[Playlist.LIKED_ID].orEmpty().isEmpty())

        viewModel.toggleSubscription("a")
        assertEquals(1, viewModel.subscribedChannels.value.size)
    }

    @Test
    fun hidingAShortOrItsChannel_removesItFromTheFeed() = runTest {
        shorts.answers.add(feed("a", "b") + testVideoSummary("c").copy(isShort = true, channelId = "UCother"))
        val viewModel = viewModel()

        memory.hideVideo("a")
        assertEquals(listOf("b", "c"), viewModel.ids)

        memory.hideChannel("UCother")
        assertEquals(listOf("b"), viewModel.ids)
    }
}
