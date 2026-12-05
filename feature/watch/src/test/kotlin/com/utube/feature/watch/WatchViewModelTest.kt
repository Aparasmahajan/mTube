package com.utube.feature.watch

import androidx.lifecycle.SavedStateHandle
import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.UnavailableReason
import com.utube.core.integrations.SkipSegment
import com.utube.core.integrations.VoteCounts
import com.utube.core.player.PlaybackFailure
import com.utube.core.player.SkipRange
import com.utube.core.data.model.SpeedRange
import com.utube.core.testing.FakeDownloadManager
import com.utube.core.testing.FakeHistoryRepository
import com.utube.core.testing.FakeSubscriptionRepository
import com.utube.core.testing.FakeUserPreferencesRepository
import com.utube.core.testing.FakeIntegrationsRepository
import com.utube.core.testing.testDownload
import com.utube.core.testing.FakePlaybackController
import com.utube.core.testing.FakeStreamRepository
import com.utube.core.testing.MainDispatcherRule
import com.utube.core.testing.testResolvedVideo
import com.utube.feature.watch.navigation.VIDEO_ID_ARG
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class WatchViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val streams = FakeStreamRepository()
    private val playback = FakePlaybackController()
    private val integrations = FakeIntegrationsRepository()
    private val downloads = FakeDownloadManager()
    private val subscriptions = FakeSubscriptionRepository()
    private val history = FakeHistoryRepository()
    private val preferences = FakeUserPreferencesRepository()

    private fun viewModel(id: String = "aaaaaaaaaaa") =
        WatchViewModel(SavedStateHandle(mapOf(VIDEO_ID_ARG to id)), streams, playback, integrations, downloads, subscriptions, history, preferences, session)

    private val session = WatchSession()

    @Test
    fun previous_goesBackThroughVideosOpenedFromThePlayer_andRestartsAtTheStart() {
        val first = viewModel("aaaaaaaaaaa")
        first.moveTo("bbbbbbbbbbb")
        val second = viewModel("bbbbbbbbbbb")

        assertEquals("aaaaaaaaaaa", second.previous())

        viewModel("aaaaaaaaaaa")
        assertEquals("nothing before the first video", null, first.previous())
    }

    @Test
    fun openingAVideoFromOutsideThePlayer_startsAFreshHistory() {
        viewModel("aaaaaaaaaaa").moveTo("bbbbbbbbbbb")
        viewModel("bbbbbbbbbbb")

        val fromFeed = viewModel("ccccccccccc")

        assertEquals(null, fromFeed.previous())
    }

    @Test
    fun resolvedVideo_isShownButPlaysOnlyOnceOnScreen() {
        val viewModel = viewModel()
        assertTrue(viewModel.uiState.value is WatchUiState.Ready)
        assertTrue(playback.playCalls.isEmpty())

        viewModel.onScreenStarted()

        assertEquals(listOf(FakePlaybackController.PlayCall("aaaaaaaaaaa", 0, true)), playback.playCalls)
    }

    @Test
    fun leavingAndReturning_resumesFromTheSavedPositionAfterAnotherVideoPlayed() {
        val first = viewModel("aaaaaaaaaaa")
        first.onScreenStarted()
        playback.positionMs = 42_000
        first.onScreenStopped()
        assertEquals("leaving the page keeps playing (mini-player)", false, playback.isPaused)

        val second = viewModel("bbbbbbbbbbb")
        second.onScreenStarted()
        second.onScreenStopped()
        first.onScreenStarted()

        assertEquals(FakePlaybackController.PlayCall("aaaaaaaaaaa", 42_000, true), playback.playCalls.last())
    }

    @Test
    fun returningFromBackground_doesNotRestartTheSameVideo() {
        val viewModel = viewModel()
        viewModel.onScreenStarted()
        viewModel.onScreenStopped()
        viewModel.onScreenStarted()

        assertEquals(1, playback.playCalls.size)
    }

    @Test
    fun stoppingAnotherPage_doesNotPauseThisVideo() {
        val first = viewModel("aaaaaaaaaaa")
        val second = viewModel("bbbbbbbbbbb")
        first.onScreenStarted()
        second.onScreenStarted() // player now belongs to the second video
        playback.isPaused = false

        first.onScreenStopped()

        assertEquals(false, playback.isPaused)
        assertEquals("bbbbbbbbbbb", playback.currentVideoId.value)
    }

    @Test
    fun loadFailure_showsErrorAndRetryRefreshes() {
        streams.enqueue("aaaaaaaaaaa", ExtractorException.ContentUnavailable(UnavailableReason.GEO_BLOCKED, "x"), testResolvedVideo("aaaaaaaaaaa"))
        val viewModel = viewModel()
        assertTrue(viewModel.uiState.value is WatchUiState.Error)

        viewModel.retry()

        assertTrue(viewModel.uiState.value is WatchUiState.Ready)
        assertEquals(listOf("aaaaaaaaaaa" to false, "aaaaaaaaaaa" to true), streams.calls)
    }

    @Test
    fun forbiddenPlayback_reResolvesOnceAndResumesAtThePosition() {
        val viewModel = viewModel()
        viewModel.onScreenStarted()
        playback.positionMs = 10_000

        playback.errors.tryEmit(PlaybackFailure("aaaaaaaaaaa", "ERROR_CODE_IO_BAD_HTTP_STATUS", isForbidden = true))
        playback.errors.tryEmit(PlaybackFailure("aaaaaaaaaaa", "ERROR_CODE_IO_BAD_HTTP_STATUS", isForbidden = true))

        assertEquals(listOf("aaaaaaaaaaa" to false, "aaaaaaaaaaa" to true), streams.calls)
        assertEquals(FakePlaybackController.PlayCall("aaaaaaaaaaa", 10_000, true), playback.playCalls.last())
        assertEquals(2, playback.playCalls.size)
    }

    @Test
    fun noPlayableCombination_isReportedAsError() {
        playback.playError = ExtractorException.NoPlayableStreams("aaaaaaaaaaa")
        val viewModel = viewModel()

        viewModel.onScreenStarted()

        assertTrue((viewModel.uiState.value as WatchUiState.Error).error is ExtractorException.NoPlayableStreams)
    }

    @Test
    fun clearingThePage_keepsPlayingInTheMiniPlayer() {
        val viewModel = viewModel()
        viewModel.onScreenStarted()

        viewModel.clearForTest()

        assertEquals("aaaaaaaaaaa", playback.currentVideoId.value)
    }

    @Test
    fun reopeningThePlayingVideo_doesNotRestartIt() {
        playback.currentVideoId.value = "aaaaaaaaaaa" // playing in the mini-player

        viewModel().onScreenStarted()

        assertTrue(playback.playCalls.isEmpty())
    }

    @Test
    fun sponsorSegments_areHandedToThePlayerAndExposed() {
        integrations.segments["aaaaaaaaaaa"] = listOf(SkipSegment("sponsor", 1_000, 5_000))

        val viewModel = viewModel()

        val expected = listOf(SkipRange(1_000, 5_000, "sponsor"))
        assertEquals(expected, viewModel.skipRanges.value)
        assertEquals(expected, playback.skipRanges["aaaaaaaaaaa"])
    }

    @Test
    fun dislikes_comeFromTheIntegration() {
        integrations.votes["aaaaaaaaaaa"] = VoteCounts(likes = 10, dislikes = 3)
        assertEquals(3L, viewModel().dislikes.value)
        assertNull(viewModel("bbbbbbbbbbb").dislikes.value)
    }

    @Test
    fun downloadedVideo_playsTheFileEvenOffline() {
        downloads.completed["aaaaaaaaaaa"] = testDownload("aaaaaaaaaaa", path = "/files/aaaaaaaaaaa.mp4")
        streams.enqueue("aaaaaaaaaaa", java.io.IOException("offline"))

        val viewModel = viewModel()
        viewModel.onScreenStarted()

        assertTrue(viewModel.uiState.value is WatchUiState.Ready)
        assertEquals(listOf("aaaaaaaaaaa" to "/files/aaaaaaaaaaa.mp4"), playback.filePlays)
        assertEquals(1, playback.playCalls.size)
    }

    @Test
    fun startDownload_usesTheResolvedVideo() {
        val viewModel = viewModel()
        val option = com.utube.core.download.DownloadOption(720, "720p", "MP4", null)

        viewModel.startDownload(option)

        assertEquals(listOf("aaaaaaaaaaa" to option), downloads.started)
    }

    @Test
    fun resumesFromHistory_andRecordsTheVideo() {
        history.resumeAt["aaaaaaaaaaa"] = 75_000

        viewModel().onScreenStarted()

        assertEquals(FakePlaybackController.PlayCall("aaaaaaaaaaa", 75_000, true), playback.playCalls.single())
        assertEquals(listOf("aaaaaaaaaaa"), history.recorded.map { it.videoId })
    }

    @Test
    fun subscribe_followsTheVideosChannel() {
        // Not runTest: its final advanceUntilIdle never ends because of the view model's
        // endless position-save loop on the shared test scheduler.
        val viewModel = viewModel()
        val collector = CoroutineScope(mainDispatcherRule.dispatcher).launch { viewModel.isSubscribed.collect {} }

        viewModel.toggleSubscription()

        assertTrue(viewModel.isSubscribed.value)
        assertEquals("Channel", subscriptions.subscriptions.value.single().name)
        collector.cancel()
    }

    @Test
    fun timestamps_areParsedFromLinks() {
        assertEquals(90L, timestampSeconds("https://www.youtube.com/watch?v=aaaaaaaaaaa&t=90"))
        assertEquals(90L, timestampSeconds("https://youtu.be/aaaaaaaaaaa?t=1m30s"))
        assertEquals(3_723L, timestampSeconds("https://www.youtube.com/watch?v=aaaaaaaaaaa&t=1h2m3s"))
        assertNull(timestampSeconds("https://www.youtube.com/watch?v=aaaaaaaaaaa"))
    }

    @Test
    fun speed_isRememberedAndRestored() {
        val viewModel = viewModel()

        viewModel.setSpeed(1.75f)

        assertEquals(1.75f, playback.speed.value)
        assertEquals(1.75f, preferences.preferences.value.playbackSpeed)

        // After an app restart the player starts at normal speed; the next watch page restores it.
        playback.speed.value = 1f
        viewModel()
        assertEquals(1.75f, playback.speed.value)
    }

    @Test
    fun savedSpeed_snapsToTheRangeFromSettings() {
        preferences.preferences.value = preferences.preferences.value.copy(
            playbackSpeed = 3.7f,
            speedRange = SpeedRange(min = 0.25f, max = 2.5f, step = 0.25f),
        )

        viewModel()

        assertEquals(2.5f, playback.speed.value)
    }

    @Test
    fun pressAndHold_playsAtTheHoldSpeed_thenGoesBack() {
        val viewModel = viewModel()
        viewModel.onScreenStarted()
        viewModel.setSpeed(1.25f)

        viewModel.hold(true)
        assertEquals(2f, playback.speed.value)

        viewModel.hold(false)
        assertEquals(1.25f, playback.speed.value)
        assertEquals("holding isn't saved as the speed", 1.25f, preferences.preferences.value.playbackSpeed)
    }
}

/** `onCleared` is protected; ViewModel.clear() is internal to lifecycle, so go through the store. */
private fun WatchViewModel.clearForTest() {
    val store = androidx.lifecycle.ViewModelStore()
    store.put("watch", this)
    store.clear()

}
