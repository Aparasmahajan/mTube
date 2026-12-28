package com.utube.feature.musichome.samples

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import com.utube.core.data.repository.SamplesRepository
import com.utube.core.data.repository.StreamRepository
import com.utube.core.extractor.music.MusicItem
import com.utube.core.player.ShortsPlayers
import com.utube.core.player.music.MusicController
import com.utube.core.player.music.toTrack
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SamplesUiState(
    val isLoading: Boolean = true,
    val error: Throwable? = null,
    val samples: List<MusicItem.Song> = emptyList(),
    /** The players of the sample on screen and the next one, by video id. */
    val players: Map<String, Player> = emptyMap(),
    val failed: Set<String> = emptySet(),
)

/**
 * Samples, as in YouTube Music: half a minute of one music video after another, on loop. The next
 * one is loaded before it's swiped to. The players only exist while the page is on screen.
 */
@HiltViewModel
class SamplesViewModel @Inject constructor(
    private val samples: SamplesRepository,
    private val streams: StreamRepository,
    private val players: ShortsPlayers,
    private val controller: MusicController,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SamplesUiState())
    val uiState: StateFlow<SamplesUiState> = _uiState.asStateFlow()

    private var current: String? = null
    private var isOnScreen = false

    /** A whole song was started from here: the sample stays quiet until the next swipe. */
    private var songStarted = false
    private var feedJob: Job? = null
    private var playJob: Job? = null
    private val retried = mutableSetOf<String>()

    init {
        players.onError = ::onPlayerError
        load()
    }

    /** Starts over with other samples. */
    fun load() {
        feedJob?.cancel()
        playJob?.cancel()
        current = null
        players.release()
        _uiState.value = SamplesUiState()
        loadMore()
    }

    private fun loadMore() {
        if (feedJob?.isActive == true) return
        feedJob = viewModelScope.launch {
            try {
                val more = samples.more(_uiState.value.samples.mapTo(mutableSetOf()) { it.videoId })
                _uiState.update { it.copy(isLoading = false, samples = (it.samples + more).distinctBy(MusicItem.Song::videoId)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, error = e.takeIf { _ -> it.samples.isEmpty() }) }
            }
            // The sample on screen now has a next one to get ready.
            current?.let { if (isOnScreen) prepareAround(it, play = players.playerFor(it) == null && !songIsPlaying()) }
        }
    }

    fun onScreenStarted() {
        isOnScreen = true
        current?.let { prepareAround(it, play = !songIsPlaying()) }
    }

    fun onScreenStopped() {
        isOnScreen = false
        playJob?.cancel()
        players.release()
        _uiState.update { it.copy(players = emptyMap()) }
    }

    /** [videoId] is the sample on screen. */
    fun onShown(videoId: String) {
        current = videoId
        songStarted = false
        viewModelScope.launch { samples.markShown(videoId) }
        if (isOnScreen) prepareAround(videoId, play = true)
        val list = _uiState.value.samples
        if (list.indexOfFirst { it.videoId == videoId } >= list.size - LOAD_MORE_BEFORE_END) loadMore()
    }

    /** The whole song, with its radio behind it. */
    fun playSong(song: MusicItem.Song) {
        songStarted = true
        controller.startRadio(song.toTrack())
    }

    private fun songIsPlaying() = songStarted && controller.state.value.isPlaying

    private fun prepareAround(videoId: String, play: Boolean) {
        val next = _uiState.value.samples.dropWhile { it.videoId != videoId }.getOrNull(1)?.videoId
        if (play) players.play(videoId) // at once, when it was prepared as the next one
        playJob?.cancel()
        playJob = viewModelScope.launch {
            val keep = setOfNotNull(videoId, next)
            prepare(videoId, keep)
            if (play) players.play(videoId)
            if (next != null) prepare(next, keep)
        }
    }

    private suspend fun prepare(videoId: String, keep: Set<String>, refresh: Boolean = false) {
        if (!refresh && players.playerFor(videoId) != null) return
        try {
            val video = streams.getVideo(videoId, refresh)
            players.prepare(video, keep, samplePart(video.details.durationSeconds))
            _uiState.update { it.copy(failed = it.failed - videoId) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _uiState.update { it.copy(failed = it.failed + videoId) }
        }
        _uiState.update { state ->
            state.copy(players = state.samples.mapNotNull { song -> players.playerFor(song.videoId)?.let { song.videoId to it } }.toMap())
        }
    }

    /** Usually expired links: look the video up again, once. */
    private fun onPlayerError(videoId: String) {
        if (!retried.add(videoId)) {
            _uiState.update { it.copy(failed = it.failed + videoId) }
            return
        }
        viewModelScope.launch {
            if (!isOnScreen) return@launch
            prepare(videoId, setOfNotNull(current, videoId), refresh = true)
            if (videoId == current && !songIsPlaying()) players.play(videoId)
        }
    }

    override fun onCleared() {
        players.onError = null
        players.release()
    }

    private companion object {
        const val LOAD_MORE_BEFORE_END = 4
    }
}

/**
 * The part of a music video to play, in milliseconds: from about the first chorus on. Null (all of
 * it) for videos too short to cut, or of unknown length.
 */
internal fun samplePart(durationSeconds: Long?): LongRange? {
    if (durationSeconds == null || durationSeconds < SAMPLE_SECONDS * 2) return null
    val start = durationSeconds * 3 / 10
    return start * 1_000..(start + SAMPLE_SECONDS) * 1_000
}

private const val SAMPLE_SECONDS = 30L
