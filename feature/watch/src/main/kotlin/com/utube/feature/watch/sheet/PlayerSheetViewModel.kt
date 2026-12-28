package com.utube.feature.watch.sheet

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import com.utube.core.data.model.toSaved
import com.utube.core.data.repository.FeedMemoryRepository
import com.utube.core.data.repository.HistoryRepository
import com.utube.core.data.repository.StreamRepository
import com.utube.core.data.repository.UserPreferencesRepository
import com.utube.core.extractor.isAgeRestricted
import com.utube.core.extractor.model.VideoDetails
import com.utube.core.extractor.model.VideoSummary
import com.utube.core.player.NowPlaying
import com.utube.core.player.PlaybackController
import com.utube.feature.watch.WatchSession
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The app's one player, as on YouTube: a page that covers everything while [State.expanded], and
 * a small video floating over the app while not. It lives above the navigation, so the video
 * keeps the same surface (and never blinks) while the pages under it come and go.
 *
 * This decides which video is in the player and what follows it; [com.utube.feature.watch.WatchViewModel]
 * loads and plays that video.
 */
@HiltViewModel
class PlayerSheetViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val playback: PlaybackController,
    private val streams: StreamRepository,
    private val history: HistoryRepository,
    private val preferences: UserPreferencesRepository,
    private val session: WatchSession,
    private val memory: FeedMemoryRepository,
) : ViewModel() {

    /** A video in the player, with the store its watch page's view model lives in. */
    class Sheet internal constructor(val videoId: String) {
        internal val store = ViewModelStore()
    }

    data class State(val sheet: Sheet? = null, val expanded: Boolean = false)

    /** The video about to play by itself, and the seconds until it does. */
    data class UpNext(val video: VideoSummary, val seconds: Int)

    private val _state = MutableStateFlow(restored())
    val state: StateFlow<State> = _state.asStateFlow()

    private val _upNext = MutableStateFlow<UpNext?>(null)
    val upNext: StateFlow<UpNext?> = _upNext.asStateFlow()
    private var nextJob: Job? = null

    /** The open player is on screen, so there's someone to show a countdown to. */
    private var isWatched = false

    val player: Player get() = playback.player
    val nowPlaying: StateFlow<NowPlaying?> = playback.nowPlaying

    init {
        viewModelScope.launch {
            var hadVideo = false
            playback.nowPlaying.collect { now ->
                when {
                    // Stopped from the notification: the floating player goes; an open page stays.
                    now == null -> if (hadVideo && !_state.value.expanded) close()
                    // Started elsewhere, such as Android Auto, or before the app was reopened.
                    now.videoId != _state.value.sheet?.videoId -> show(now.videoId, _state.value.expanded)
                }
                hadVideo = now != null
            }
        }
        viewModelScope.launch { playback.ended.collect(::onEnded) }
    }

    /** Opens [videoId] in the full player: from the start, or as it is if it's already in there. */
    fun open(videoId: String) {
        cancelUpNext()
        // The old video must not play on under the new one's title while that loads.
        if (playback.currentVideoId.value.let { it != null && it != videoId }) playback.pause()
        show(videoId, expanded = true)
    }

    fun expand() = setExpanded(true)

    fun minimize() = setExpanded(false)

    /** Stops the video and takes the player away. */
    fun close() {
        cancelUpNext()
        val sheet = _state.value.sheet ?: return
        update(State())
        // First, since the watch page remembers the position as it goes.
        sheet.store.clear()
        playback.stop()
    }

    fun onWatched(watched: Boolean) {
        isWatched = watched
    }

    fun playNextNow() {
        val next = _upNext.value?.video ?: return
        nextJob?.cancel()
        nextJob = viewModelScope.launch { playNext(next) }
    }

    fun cancelUpNext() {
        nextJob?.cancel()
        _upNext.value = null
    }

    private fun onEnded(videoId: String) {
        if (videoId != _state.value.sheet?.videoId) return
        nextJob?.cancel()
        nextJob = viewModelScope.launch {
            if (!preferences.preferences.first().autoplayNext) return@launch
            val next = quietly { nextPlayable(streams.getVideo(videoId).details) } ?: return@launch
            if (isWatched && _state.value.expanded) {
                for (seconds in COUNTDOWN_SECONDS downTo 1) {
                    _upNext.value = UpNext(next, seconds)
                    delay(1_000)
                }
            }
            playNext(next)
        }
    }

    /** What plays after [details], passing over videos that would stop to have the viewer's age confirmed. */
    private suspend fun nextPlayable(details: VideoDetails): VideoSummary? {
        val hidden = memory.hidden.first()
        val restricted = mutableSetOf<String>()
        while (restricted.size < MAX_PASSED_OVER) {
            val next = session.nextOf(details, hidden, restricted) ?: return null
            if (!needsAgeCheck(next.id)) return next
            restricted += next.id
        }
        return null
    }

    /** The answer is kept for a while, so the video starts sooner too. */
    private suspend fun needsAgeCheck(videoId: String): Boolean = try {
        streams.getVideo(videoId)
        false
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        e.isAgeRestricted
    }

    private suspend fun playNext(next: VideoSummary) {
        _upNext.value = null
        val from = _state.value.sheet?.videoId ?: return
        session.advance(from, next.id)
        if (isWatched) {
            show(next.id, _state.value.expanded)
            return
        }
        // In the background no page is running to load it, so play it from here.
        quietly {
            val video = streams.getVideo(next.id)
            playback.play(video)
            history.record(video.details.toSaved())
        }
    }

    private suspend fun <T> quietly(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private fun setExpanded(expanded: Boolean) {
        val current = _state.value
        if (current.sheet != null) update(current.copy(expanded = expanded))
    }

    private fun show(videoId: String, expanded: Boolean) {
        val old = _state.value.sheet
        if (old?.videoId == videoId) return setExpanded(expanded)
        update(State(Sheet(videoId), expanded))
        old?.store?.clear()
    }

    private fun update(state: State) {
        _state.update { state }
        // Only an open page is worth restoring; a floating video ended with the process.
        savedState[OPEN_VIDEO] = state.sheet?.videoId?.takeIf { state.expanded }
    }

    private fun restored(): State =
        savedState.get<String>(OPEN_VIDEO)?.let { State(Sheet(it), expanded = true) } ?: State()

    override fun onCleared() {
        _state.value.sheet?.store?.clear()
    }

    private companion object {
        const val OPEN_VIDEO = "openVideo"
        const val COUNTDOWN_SECONDS = 5
        const val MAX_PASSED_OVER = 5
    }
}
