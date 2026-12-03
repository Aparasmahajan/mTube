package com.utube.feature.channel

import androidx.lifecycle.SavedStateHandle
import com.utube.core.extractor.model.PageToken
import com.utube.core.extractor.model.VideoPage
import com.utube.core.testing.FakeChannelRepository
import com.utube.core.testing.FakeSubscriptionRepository
import com.utube.core.testing.MainDispatcherRule
import com.utube.core.testing.testChannelPage
import com.utube.core.testing.testVideoSummary
import com.utube.feature.channel.navigation.CHANNEL_ID_ARG
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChannelViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val id = "UC" + "c".repeat(22)
    private val channels = FakeChannelRepository()
    private val subscriptions = FakeSubscriptionRepository()

    private fun viewModel() = ChannelViewModel(SavedStateHandle(mapOf(CHANNEL_ID_ARG to id)), channels, subscriptions)

    @Test
    fun loadsAndPages() {
        channels.channels[id] = testChannelPage(id, listOf(testVideoSummary("aaaaaaaaaaa")), next = PageToken("p2"))
        channels.morePages += VideoPage(listOf(testVideoSummary("aaaaaaaaaaa"), testVideoSummary("bbbbbbbbbbb")), null)
        val viewModel = viewModel()

        viewModel.loadMore()

        val state = viewModel.uiState.value as ChannelUiState.Ready
        assertEquals(listOf("aaaaaaaaaaa", "bbbbbbbbbbb"), state.videos.map { it.id })
        assertEquals(null, state.nextPage)
    }

    @Test
    fun subscribeToggles() = runTest {
        channels.channels[id] = testChannelPage(id)
        val viewModel = viewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.isSubscribed.collect {} }

        viewModel.toggleSubscription()
        assertTrue(viewModel.isSubscribed.value)
        assertEquals("Channel $id", subscriptions.subscriptions.value.single().name)

        viewModel.toggleSubscription()
        assertEquals(false, viewModel.isSubscribed.value)
    }

    @Test
    fun failure_showsError() {
        channels.channels[id] = IllegalStateException("boom")
        assertTrue(viewModel().uiState.value is ChannelUiState.Error)
    }
}
