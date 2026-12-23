package com.utube.feature.subscriptions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.utube.core.data.model.Subscription
import com.utube.core.data.repository.SubscriptionRepository
import com.utube.core.extractor.model.VideoSummary
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SubscriptionsUiState(
    val isLoading: Boolean = true,
    val channels: List<Subscription> = emptyList(),
    /** Channel the feed is narrowed to, as when tapping an avatar on YouTube. */
    val selectedChannel: String? = null,
    val videos: List<VideoSummary> = emptyList(),
    /** The newest Shorts, for the shelf between the videos. */
    val shorts: List<VideoSummary> = emptyList(),
    val isRefreshing: Boolean = false,
    /** Channels whose feed couldn't be fetched in the last refresh. */
    val failedChannels: Int = 0,
)

@HiltViewModel
class SubscriptionsViewModel @Inject constructor(
    private val subscriptions: SubscriptionRepository,
) : ViewModel() {

    private val selected = MutableStateFlow<String?>(null)
    private val refreshing = MutableStateFlow(false)
    private val failures = MutableStateFlow(0)

    val uiState: StateFlow<SubscriptionsUiState> = combine(
        subscriptions.subscriptions,
        subscriptions.feed,
        selected,
        refreshing,
        failures,
    ) { channels, feed, channel, isRefreshing, failed ->
        val (shorts, videos) = feed.filter { channel == null || it.channelId == channel }.partition { it.isShort }
        SubscriptionsUiState(
            isLoading = false,
            channels = channels,
            selectedChannel = channel?.takeIf { id -> channels.any { it.channelId == id } },
            videos = videos,
            shorts = shorts.take(if (channel == null) SHELF_SIZE else CHANNEL_SHELF_SIZE),
            isRefreshing = isRefreshing,
            failedChannels = failed,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SubscriptionsUiState())

    init {
        // Refresh once per app start, like YouTube's feed on opening the tab.
        viewModelScope.launch {
            if (subscriptions.subscriptions.first().isNotEmpty()) refresh()
        }
    }

    fun select(channelId: String?) {
        selected.value = if (selected.value == channelId) null else channelId
    }

    fun refresh() {
        if (refreshing.value) return
        refreshing.value = true
        viewModelScope.launch {
            try {
                failures.value = subscriptions.refreshFeed().failed
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failures.value = -1
            } finally {
                refreshing.value = false
            }
        }
    }

    private companion object {
        const val SHELF_SIZE = 4
        const val CHANNEL_SHELF_SIZE = 12
    }
}
