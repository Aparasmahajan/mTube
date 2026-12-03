package com.utube.feature.watch.mini

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.utube.core.data.repository.HistoryRepository
import kotlinx.coroutines.launch
import androidx.media3.common.Player
import com.utube.core.player.NowPlaying
import com.utube.core.player.PlaybackController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow

@HiltViewModel
class MiniPlayerViewModel @Inject constructor(
    private val playback: PlaybackController,
    private val history: HistoryRepository,
) : ViewModel() {
    val nowPlaying: StateFlow<NowPlaying?> = playback.nowPlaying
    val player: Player get() = playback.player

    fun close() {
        val videoId = playback.nowPlaying.value?.videoId
        val position = playback.currentPositionMs()
        playback.stop()
        if (videoId != null) viewModelScope.launch { history.savePosition(videoId, position) }
    }
}
