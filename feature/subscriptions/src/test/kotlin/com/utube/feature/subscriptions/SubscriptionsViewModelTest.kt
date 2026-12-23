package com.utube.feature.subscriptions

import com.utube.core.data.repository.ChannelToFollow
import com.utube.core.testing.FakeSubscriptionRepository
import com.utube.core.testing.MainDispatcherRule
import com.utube.core.testing.testVideoSummary
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SubscriptionsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repo = FakeSubscriptionRepository()
    private val a = "UC" + "a".repeat(22)
    private val b = "UC" + "b".repeat(22)

    @Test
    fun refreshesOnOpen_andFiltersByChannel() = runTest {
        repo.subscribe(ChannelToFollow(a, "A"))
        repo.subscribe(ChannelToFollow(b, "B"))
        repo.feed.value = listOf(
            testVideoSummary("aaaaaaaaaaa").copy(channelId = a),
            testVideoSummary("bbbbbbbbbbb").copy(channelId = b),
        )
        val viewModel = SubscriptionsViewModel(repo)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        assertEquals(1, repo.refreshes)
        assertEquals(2, viewModel.uiState.value.videos.size)

        viewModel.select(b)
        assertEquals(listOf("bbbbbbbbbbb"), viewModel.uiState.value.videos.map { it.id })

        viewModel.select(b) // tapping again clears the filter
        assertEquals(2, viewModel.uiState.value.videos.size)
    }

    @Test
    fun shorts_haveTheirOwnShelf() = runTest {
        repo.subscribe(ChannelToFollow(a, "A"))
        repo.feed.value = listOf(testVideoSummary("video").copy(channelId = a)) +
            (1..6).map { testVideoSummary("short$it").copy(channelId = a, isShort = true) }
        val viewModel = SubscriptionsViewModel(repo)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        assertEquals(listOf("video"), viewModel.uiState.value.videos.map { it.id })
        assertEquals(4, viewModel.uiState.value.shorts.size)

        viewModel.select(a)
        assertEquals("a chosen channel shows more of them", 6, viewModel.uiState.value.shorts.size)
    }

    @Test
    fun noSubscriptions_noRefresh() = runTest {
        val viewModel = SubscriptionsViewModel(repo)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        assertEquals(0, repo.refreshes)
        assertEquals(emptyList<Any>(), viewModel.uiState.value.channels)
    }
}
