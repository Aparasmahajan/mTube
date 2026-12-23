package com.utube.feature.home

import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.model.FeedKind
import com.utube.core.extractor.model.VideoPage
import com.utube.core.testing.FakeAccountRepository
import com.utube.core.testing.FakeFeedMemoryRepository
import com.utube.core.testing.FakeFeedRepository
import com.utube.core.testing.FakeRecommendationRepository
import com.utube.core.testing.FakeShortsRepository
import com.utube.core.testing.MainDispatcherRule
import com.utube.core.testing.nextPageToken
import com.utube.core.testing.testProfile
import com.utube.core.testing.testVideoSummary
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class HomeViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val feeds = FakeFeedRepository()
    private val recommendations = FakeRecommendationRepository()
    private val accounts = FakeAccountRepository()

    private val shorts = FakeShortsRepository()
    private val memory = FakeFeedMemoryRepository()

    private fun viewModel() = HomeViewModel(feeds, recommendations, accounts, shorts, memory)

    private fun page(vararg ids: String, more: Boolean = false) =
        VideoPage(ids.map { testVideoSummary(it) }, if (more) nextPageToken() else null)

    private val HomeUiState.ids get() = (content as FeedContent.Loaded).videos.map { it.id }

    private val gaming = HomeFeed.Public(FeedKind.GAMING)
    private val live = HomeFeed.Public(FeedKind.LIVE)

    @Test
    fun signedOut_startsOnForYou() {
        recommendations.answers.add(listOf(testVideoSummary("a"), testVideoSummary("b")))

        val state = viewModel().uiState.value

        assertEquals(DEFAULT_FEEDS, state.feeds)
        assertEquals(HomeFeed.ForYou, state.selected)
        assertEquals(listOf("a", "b"), state.ids)
        assertNull((state.content as FeedContent.Loaded).nextPage)
        assertEquals(listOf(false), recommendations.calls)
    }

    @Test
    fun signedIn_startsOnThePersonalFeedWithoutComputingForYou() {
        val profile = testProfile("Paras")
        accounts.activate(profile)
        accounts.feedPages += page("p1", more = true)

        val state = viewModel().uiState.value

        assertEquals(HomeFeed.Personal(profile.key, "Paras"), state.selected)
        assertEquals(listOf(state.selected) + DEFAULT_FEEDS, state.feeds)
        assertEquals(listOf("p1"), state.ids)
        assertTrue(recommendations.calls.isEmpty())
        assertEquals("the profile's subscriptions are synced", 1, accounts.dueSyncCalls)
    }

    @Test
    fun signedOut_doesNotSyncSubscriptions() {
        recommendations.answers.add(listOf(testVideoSummary("a")))

        viewModel()

        assertEquals(0, accounts.dueSyncCalls)
    }

    @Test
    fun personalFeed_pagesWithContinuations() {
        accounts.activate(testProfile())
        accounts.feedPages += page("a", "b", more = true)
        accounts.morePages += page("b", "c")
        val viewModel = viewModel()

        viewModel.loadMore()

        val content = viewModel.uiState.value.content as FeedContent.Loaded
        assertEquals(listOf("a", "b", "c"), content.videos.map { it.id })
        assertNull(content.nextPage)
    }

    @Test
    fun signingInLater_addsAndShowsThePersonalChip() = runTest {
        val viewModel = viewModel()
        accounts.feedPages += page("mine")

        accounts.signIn("SAPISID=x")

        val state = viewModel.uiState.value
        assertTrue(state.selected is HomeFeed.Personal)
        assertEquals(listOf("mine"), state.ids)
    }

    @Test
    fun signingOut_removesThePersonalChipAndFallsBackToForYou() = runTest {
        val profile = testProfile()
        accounts.activate(profile)
        accounts.feedPages += page("mine")
        recommendations.answers.add(listOf(testVideoSummary("local")))
        val viewModel = viewModel()

        accounts.signOut(profile.accountId)

        val state = viewModel.uiState.value
        assertEquals(DEFAULT_FEEDS, state.feeds)
        assertEquals(HomeFeed.ForYou, state.selected)
        assertEquals(listOf("local"), state.ids)
        assertTrue(state.contents.keys.none { it is HomeFeed.Personal })
    }

    @Test
    fun expiredSignIn_showsTheError() {
        accounts.activate(testProfile())
        accounts.feedPages += ExtractorException.SignedOut()

        val content = viewModel().uiState.value.content

        assertTrue((content as FeedContent.Error).error is ExtractorException.SignedOut)
    }

    @Test
    fun failure_showsErrorAndSelectingAgainRetries() {
        recommendations.answers += ExtractorException.Network("offline")
        recommendations.answers.add(listOf(testVideoSummary("a")))
        val viewModel = viewModel()
        assertTrue(viewModel.uiState.value.content is FeedContent.Error)

        viewModel.select(HomeFeed.ForYou)

        assertEquals(listOf("a"), viewModel.uiState.value.ids)
    }

    @Test
    fun switchingFeeds_keepsLoadedContent() {
        feeds.enqueue(FeedKind.GAMING, page("g"))
        feeds.enqueue(FeedKind.LIVE, page("l"))
        val viewModel = viewModel()

        viewModel.select(gaming)
        viewModel.select(live)
        viewModel.select(gaming)

        assertEquals(listOf(FeedKind.GAMING, FeedKind.LIVE), feeds.requested)
        assertEquals(listOf("g"), viewModel.uiState.value.ids)
    }

    @Test
    fun publicFeed_loadMoreAppendsWithoutDuplicates() {
        feeds.enqueue(FeedKind.GAMING, page("a", "b", more = true))
        feeds.morePages += page("b", "c")
        val viewModel = viewModel()
        viewModel.select(gaming)

        viewModel.loadMore()

        val content = viewModel.uiState.value.content as FeedContent.Loaded
        assertEquals(listOf("a", "b", "c"), content.videos.map { it.id })
        assertFalse(content.isLoadingMore)
    }

    @Test
    fun loadMoreFailure_keepsItemsAndReportsError() {
        feeds.enqueue(FeedKind.GAMING, page("a", more = true))
        feeds.morePages += ExtractorException.Network("offline")
        val viewModel = viewModel()
        viewModel.select(gaming)

        viewModel.loadMore()

        val content = viewModel.uiState.value.content as FeedContent.Loaded
        assertEquals(listOf("a"), content.videos.map { it.id })
        assertTrue(content.loadMoreError is ExtractorException.Network)
    }

    @Test
    fun refreshingForYou_asksForFreshRecommendations() {
        recommendations.answers.add(listOf(testVideoSummary("old")))
        recommendations.answers.add(listOf(testVideoSummary("new")))
        val viewModel = viewModel()

        viewModel.refresh()

        val state = viewModel.uiState.value
        assertFalse(state.isRefreshing)
        assertEquals(listOf("new"), state.ids)
        assertEquals(listOf(false, true), recommendations.calls)
    }

    @Test
    fun forYou_keepsGoingUntilNothingNewIsFound() {
        recommendations.answers.add(listOf(testVideoSummary("a")))
        recommendations.moreAnswers.add(listOf(testVideoSummary("b")))
        val viewModel = viewModel()

        viewModel.loadMore()
        assertEquals(listOf("a", "b"), viewModel.uiState.value.ids)

        viewModel.loadMore() // finds nothing
        viewModel.loadMore() // so this one doesn't ask
        assertEquals(listOf(listOf("a"), listOf("a", "b")), recommendations.moreCalls)
        assertFalse((viewModel.uiState.value.content as FeedContent.Loaded).hasMore)
    }

    @Test
    fun personalFeed_leavesOutWhatWasShownBefore_andShorts() {
        accounts.activate(testProfile())
        val videos = (1..12).map { testVideoSummary("v$it") } + testVideoSummary("short").copy(isShort = true)
        accounts.feedPages += VideoPage(videos, null)
        listOf("v1", "v2").forEach { memory.shown[it] = java.time.Instant.EPOCH }

        assertEquals((3..12).map { "v$it" }, viewModel().uiState.value.ids)
    }

    @Test
    fun publicFeed_movesSeenVideosToTheEnd() {
        memory.shown["a"] = java.time.Instant.EPOCH
        feeds.enqueue(FeedKind.GAMING, page("a", "b", "c"))
        val viewModel = viewModel()

        viewModel.select(gaming)

        assertEquals(listOf("b", "c", "a"), viewModel.uiState.value.ids)
    }

    @Test
    fun pagesOfRepeats_areSkipped() {
        accounts.activate(testProfile())
        accounts.feedPages += page("a", "b", more = true)
        accounts.morePages += page("a", more = true)
        accounts.morePages += page("c")
        val viewModel = viewModel()

        viewModel.loadMore()

        assertEquals(listOf("a", "b", "c"), viewModel.uiState.value.ids)
    }

    @Test
    fun shownVideos_areRememberedOnce_andHidingTakesEffectAtOnce() = runTest {
        recommendations.answers.add(listOf(testVideoSummary("a"), testVideoSummary("b")))
        val viewModel = viewModel()

        viewModel.onShown(listOf("a"))
        assertEquals(setOf("a"), memory.shown.keys)

        memory.hideVideo("b")
        assertEquals(listOf("a"), viewModel.uiState.value.ids)
    }

    @Test
    fun shortsFailing_leavesHomeWithoutShelves() {
        recommendations.answers.add(listOf(testVideoSummary("a")))
        shorts.answers += ExtractorException.Network("offline")

        val state = viewModel().uiState.value

        assertEquals(listOf("a"), state.ids)
        assertTrue(state.shorts.isEmpty())
    }

    @Test
    fun shelves_followTheThirdVideoThenEveryEighth() {
        assertEquals(listOf(2 to 0, 10 to 1, 18 to 2), (0..20).map { it to shelfAfter(it) }.filter { it.second >= 0 })
    }

    @Test
    fun unknownFeed_isIgnored() {
        val viewModel = viewModel()

        viewModel.select(HomeFeed.Personal("gone", "Gone"))

        assertEquals(HomeFeed.ForYou, viewModel.uiState.value.selected)
    }
}
