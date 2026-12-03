package com.utube.feature.library

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.utube.core.data.model.HistoryEntry
import com.utube.core.data.model.Playlist
import com.utube.core.data.model.PlaylistItem
import com.utube.core.data.repository.ChannelRepository
import com.utube.core.data.repository.HistoryRepository
import com.utube.core.data.repository.PlaylistRepository
import com.utube.core.data.repository.UserPreferencesRepository
import com.utube.core.extractor.model.PageToken
import com.utube.core.extractor.model.PlaylistPage
import com.utube.core.extractor.model.VideoSummary
import com.utube.feature.library.navigation.PLAYLIST_ID_ARG
import com.utube.feature.library.navigation.YOUTUBE_PLAYLIST_ID_ARG
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The You tab: recent history and playlists. */
@HiltViewModel
class LibraryViewModel @Inject constructor(
    history: HistoryRepository,
    private val playlists: PlaylistRepository,
) : ViewModel() {
    /** Null until loaded. */
    val recent: StateFlow<List<HistoryEntry>?> = history.history(limit = 20)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val playlistList: StateFlow<List<Playlist>> = playlists.playlists
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun createPlaylist(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { playlists.create(name) }
    }
}

@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val history: HistoryRepository,
    private val preferences: UserPreferencesRepository,
) : ViewModel() {
    val entries: StateFlow<List<HistoryEntry>?> = history.history()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val isPaused: StateFlow<Boolean> = preferences.preferences.map { it.historyPaused }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun remove(videoId: String) {
        viewModelScope.launch { history.remove(videoId) }
    }

    fun clear() {
        viewModelScope.launch { history.clear() }
    }

    fun setPaused(paused: Boolean) {
        viewModelScope.launch { preferences.setHistoryPaused(paused) }
    }
}

@HiltViewModel
class PlaylistViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val playlists: PlaylistRepository,
) : ViewModel() {
    val playlistId: Long = checkNotNull(savedStateHandle.get<Long>(PLAYLIST_ID_ARG)) { "PlaylistRoute without an id" }

    val playlist: StateFlow<Playlist?> = playlists.playlist(playlistId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val items: StateFlow<List<PlaylistItem>?> = playlists.items(playlistId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun remove(videoId: String) {
        viewModelScope.launch { playlists.remove(playlistId, videoId) }
    }

    fun rename(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { playlists.rename(playlistId, name) }
    }

    fun delete() {
        viewModelScope.launch { playlists.delete(playlistId) }
    }
}

sealed interface YoutubePlaylistUiState {
    data object Loading : YoutubePlaylistUiState
    data class Error(val error: Throwable) : YoutubePlaylistUiState
    data class Ready(
        val playlist: PlaylistPage,
        val videos: List<VideoSummary>,
        val nextPage: PageToken?,
        val isLoadingMore: Boolean = false,
        val loadMoreError: Throwable? = null,
    ) : YoutubePlaylistUiState
}

/** A public YouTube playlist (from search). */
@HiltViewModel
class YoutubePlaylistViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val channels: ChannelRepository,
) : ViewModel() {
    private val playlistId: String = checkNotNull(savedStateHandle[YOUTUBE_PLAYLIST_ID_ARG]) { "No playlist id" }

    private val _uiState = MutableStateFlow<YoutubePlaylistUiState>(YoutubePlaylistUiState.Loading)
    val uiState: StateFlow<YoutubePlaylistUiState> = _uiState.asStateFlow()

    private var job: Job? = null

    init {
        load()
    }

    fun retry() = load()

    fun loadMore() {
        val state = _uiState.value as? YoutubePlaylistUiState.Ready ?: return
        val token = state.nextPage ?: return
        if (state.isLoadingMore || job?.isActive == true) return
        _uiState.value = state.copy(isLoadingMore = true, loadMoreError = null)
        job = viewModelScope.launch {
            try {
                val next = channels.playlistMore(token)
                update { it.copy(videos = (it.videos + next.items).distinctBy(VideoSummary::id), nextPage = next.nextPage, isLoadingMore = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                update { it.copy(isLoadingMore = false, loadMoreError = e) }
            }
        }
    }

    private fun load() {
        job?.cancel()
        _uiState.value = YoutubePlaylistUiState.Loading
        job = viewModelScope.launch {
            _uiState.value = try {
                val page = channels.playlist(playlistId)
                YoutubePlaylistUiState.Ready(page, page.videos.items.distinctBy(VideoSummary::id), page.videos.nextPage)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                YoutubePlaylistUiState.Error(e)
            }
        }
    }

    private fun update(transform: (YoutubePlaylistUiState.Ready) -> YoutubePlaylistUiState.Ready) =
        _uiState.update { (it as? YoutubePlaylistUiState.Ready)?.let(transform) ?: it }
}
