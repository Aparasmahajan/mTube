package com.utube.feature.lyrics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.utube.core.data.model.Lyrics
import com.utube.core.data.model.LyricsQuery
import com.utube.core.data.repository.LyricsRepository
import com.utube.core.player.music.MusicController
import com.utube.core.player.music.MusicTrack
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LyricsUiState(
    val track: MusicTrack? = null,
    val content: LyricsContent = LyricsContent.Loading,
)

sealed interface LyricsContent {
    data object Loading : LyricsContent
    data object NotFound : LyricsContent
    data class Error(val error: Throwable) : LyricsContent
    data class Loaded(val lyrics: Lyrics) : LyricsContent
}

/** Lyrics for whatever the music player is playing; follows skips and queue changes. */
@HiltViewModel
class LyricsViewModel @Inject constructor(
    private val controller: MusicController,
    private val repository: LyricsRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LyricsUiState())
    val uiState: StateFlow<LyricsUiState> = _uiState.asStateFlow()

    /** Playback position, polled while the lyrics are on screen. */
    val positionMs: StateFlow<Long> = flow {
        while (true) {
            emit(controller.positionMs())
            delay(POSITION_INTERVAL_MS)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(1_000), 0L)

    private var job: Job? = null

    init {
        viewModelScope.launch {
            controller.state.map { it.current }.distinctUntilChangedBy { it?.videoId }.collect { load(it) }
        }
    }

    fun retry() = load(_uiState.value.track)

    /** Jumps to a tapped line. */
    fun seekTo(positionMs: Long) = controller.seekTo(positionMs)

    private fun load(track: MusicTrack?) {
        job?.cancel()
        if (track == null) {
            _uiState.value = LyricsUiState()
            return
        }
        _uiState.value = LyricsUiState(track, LyricsContent.Loading)
        job = viewModelScope.launch {
            val content = try {
                repository.lyrics(track.toQuery())?.let(LyricsContent::Loaded) ?: LyricsContent.NotFound
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LyricsContent.Error(e)
            }
            _uiState.update { if (it.track?.videoId == track.videoId) it.copy(content = content) else it }
        }
    }

    private fun MusicTrack.toQuery() = LyricsQuery(videoId, title, artists, album, durationSeconds)

    private companion object {
        const val POSITION_INTERVAL_MS = 200L
    }
}
