package com.utube.feature.channel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.utube.core.data.repository.ChannelRepository
import com.utube.core.data.repository.ChannelToFollow
import com.utube.core.data.repository.SubscriptionRepository
import com.utube.core.extractor.model.ChannelDetails
import com.utube.core.extractor.model.PageToken
import com.utube.core.extractor.model.VideoSummary
import com.utube.feature.channel.navigation.CHANNEL_ID_ARG
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface ChannelUiState {
    data object Loading : ChannelUiState
    data class Error(val error: Throwable) : ChannelUiState
    data class Ready(
        val channel: ChannelDetails,
        val videos: List<VideoSummary>,
        val nextPage: PageToken?,
        val isLoadingMore: Boolean = false,
        val loadMoreError: Throwable? = null,
    ) : ChannelUiState
}

@HiltViewModel
class ChannelViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val channels: ChannelRepository,
    private val subscriptions: SubscriptionRepository,
) : ViewModel() {

    val channelId: String = checkNotNull(savedStateHandle[CHANNEL_ID_ARG]) { "ChannelRoute without a channel id" }

    private val _uiState = MutableStateFlow<ChannelUiState>(ChannelUiState.Loading)
    val uiState: StateFlow<ChannelUiState> = _uiState.asStateFlow()

    val isSubscribed: StateFlow<Boolean> = subscriptions.isSubscribed(channelId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private var job: Job? = null

    init {
        load()
    }

    fun retry() = load()

    fun loadMore() {
        val state = _uiState.value as? ChannelUiState.Ready ?: return
        val token = state.nextPage ?: return
        if (state.isLoadingMore || job?.isActive == true) return
        _uiState.value = state.copy(isLoadingMore = true, loadMoreError = null)
        job = viewModelScope.launch {
            try {
                val next = channels.channelVideosMore(token)
                updateReady { it.copy(videos = (it.videos + next.items).distinctBy(VideoSummary::id), nextPage = next.nextPage, isLoadingMore = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateReady { it.copy(isLoadingMore = false, loadMoreError = e) }
            }
        }
    }

    fun toggleSubscription() {
        val channel = (_uiState.value as? ChannelUiState.Ready)?.channel ?: return
        viewModelScope.launch {
            if (isSubscribed.value) {
                subscriptions.unsubscribe(channelId)
            } else {
                val avatar = channel.avatars.filter { it.width in 1..300 }.maxByOrNull { it.width } ?: channel.avatars.firstOrNull()
                subscriptions.subscribe(ChannelToFollow(channelId, channel.name, avatar?.url))
            }
        }
    }

    private fun load() {
        job?.cancel()
        _uiState.value = ChannelUiState.Loading
        job = viewModelScope.launch {
            _uiState.value = try {
                val page = channels.channel(channelId)
                ChannelUiState.Ready(page.channel, page.videos.items.distinctBy(VideoSummary::id), page.videos.nextPage)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ChannelUiState.Error(e)
            }
        }
    }

    private fun updateReady(transform: (ChannelUiState.Ready) -> ChannelUiState.Ready) =
        _uiState.update { (it as? ChannelUiState.Ready)?.let(transform) ?: it }
}
