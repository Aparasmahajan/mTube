package com.utube.feature.shorts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import com.utube.core.data.model.toSaved
import com.utube.core.data.repository.HistoryRepository
import com.utube.core.data.repository.ShortsRepository
import com.utube.core.data.repository.StreamRepository
import com.utube.core.extractor.model.VideoSummary
import com.utube.core.player.PlaybackController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface ShortsUiState {
    data object Loading : ShortsUiState
    data object Empty : ShortsUiState
    data class Error(val error: Throwable) : ShortsUiState
    data class Ready(val shorts: List<VideoSummary>) : ShortsUiState
}

/**
 * The Shorts feed: a vertical pager where the Short on screen plays on the shared player, on
 * loop, as on YouTube. Leaving the tab stops it, so the Short doesn't linger in the mini player.
 */
@HiltViewModel
class ShortsViewModel @Inject constructor(
    private val shorts: ShortsRepository,
    private val streams: StreamRepository,
    private val playback: PlaybackController,
    private val history: HistoryRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow<ShortsUiState>(ShortsUiState.Loading)
    val uiState: StateFlow<ShortsUiState> = _uiState.asStateFlow()

    val player: Player get() = playback.player

    private var playJob: Job? = null
    private var playing: String? = null

    init {
        load(refresh = false)
    }

    fun load(refresh: Boolean) {
        _uiState.value = ShortsUiState.Loading
        playing = null
        viewModelScope.launch {
            _uiState.value = try {
                shorts.feed(refresh).let { if (it.isEmpty()) ShortsUiState.Empty else ShortsUiState.Ready(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ShortsUiState.Error(e)
            }
        }
    }

    /** The pager settled on [index]: play that Short, from the start, on loop. */
    fun onShortShown(index: Int) {
        val short = (_uiState.value as? ShortsUiState.Ready)?.shorts?.getOrNull(index) ?: return
        if (short.id == playing && playback.currentVideoId.value == short.id) {
            playback.player.play()
            return
        }
        playing = short.id
        playJob?.cancel()
        playJob = viewModelScope.launch {
            try {
                val resolved = streams.getVideo(short.id)
                if (playing != short.id) return@launch
                playback.play(resolved)
                playback.player.repeatMode = Player.REPEAT_MODE_ONE
                history.record(resolved.details.toSaved())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // An unplayable Short: the user swipes on, as on YouTube.
            }
        }
    }

    fun togglePause() {
        if (playback.player.isPlaying) playback.player.pause() else playback.player.play()
    }

    /** Leaving the tab (or the app): stop the Short rather than keep it in the mini player. */
    fun onScreenStopped() {
        playJob?.cancel()
        if (playing != null && playback.currentVideoId.value == playing) {
            playback.player.repeatMode = Player.REPEAT_MODE_OFF
            playback.stop()
        }
        playing = null
    }

    override fun onCleared() {
        onScreenStopped()
    }
}
