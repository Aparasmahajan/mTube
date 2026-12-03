package com.utube.feature.musichome

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.utube.core.extractor.music.MusicExtractor
import com.utube.core.extractor.music.MusicItem
import com.utube.core.extractor.music.MusicSection
import com.utube.core.player.music.MusicController
import com.utube.core.player.music.toTrack
import com.utube.core.ui.component.ErrorState
import com.utube.core.ui.component.LoadingState
import com.utube.core.ui.component.MessageState
import com.utube.core.ui.component.OnNearEnd
import com.utube.core.ui.component.PagingFooter
import com.utube.core.ui.music.MusicShelf
import com.utube.core.ui.music.rememberItemClick
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface MusicHomeUiState {
    data object Loading : MusicHomeUiState
    data class Error(val error: Throwable) : MusicHomeUiState
    data class Ready(
        val sections: List<MusicSection>,
        val continuation: String?,
        val isRefreshing: Boolean = false,
        val isLoadingMore: Boolean = false,
        val moreError: Throwable? = null,
    ) : MusicHomeUiState
}

@HiltViewModel
class MusicHomeViewModel @Inject constructor(
    private val music: MusicExtractor,
    private val player: MusicController,
) : ViewModel() {

    private val _uiState = MutableStateFlow<MusicHomeUiState>(MusicHomeUiState.Loading)
    val uiState: StateFlow<MusicHomeUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    init {
        load(refreshing = false)
    }

    fun retry() {
        _uiState.value = MusicHomeUiState.Loading
        load(refreshing = false)
    }

    fun refresh() {
        _uiState.update { (it as? MusicHomeUiState.Ready)?.copy(isRefreshing = true) ?: it }
        load(refreshing = true)
    }

    private fun load(refreshing: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.value = try {
                val page = music.home()
                MusicHomeUiState.Ready(page.sections, page.continuation)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val current = _uiState.value
                if (refreshing && current is MusicHomeUiState.Ready) current.copy(isRefreshing = false) else MusicHomeUiState.Error(e)
            }
        }
    }

    /** Home continues with more shelves as you scroll, like YouTube Music's. */
    fun loadMore() {
        val state = _uiState.value as? MusicHomeUiState.Ready ?: return
        val continuation = state.continuation ?: return
        if (state.isLoadingMore || state.isRefreshing || loadJob?.isActive == true) return
        _uiState.value = state.copy(isLoadingMore = true, moreError = null)
        loadJob = viewModelScope.launch {
            try {
                val page = music.homeMore(continuation)
                _uiState.update { current ->
                    (current as? MusicHomeUiState.Ready)?.copy(
                        sections = current.sections + page.sections,
                        continuation = page.continuation,
                        isLoadingMore = false,
                    ) ?: current
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { (it as? MusicHomeUiState.Ready)?.copy(isLoadingMore = false, moreError = e) ?: it }
            }
        }
    }

    /** A song tapped on Home plays with its radio, as in YouTube Music. */
    fun play(song: MusicItem.Song) = player.startRadio(song.toTrack())
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MusicHomeScreen(
    modifier: Modifier = Modifier,
    viewModel: MusicHomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val onItemClick = rememberItemClick(viewModel::play)
    when (val current = state) {
        MusicHomeUiState.Loading -> LoadingState(modifier)
        is MusicHomeUiState.Error -> ErrorState(current.error, onRetry = viewModel::retry, modifier = modifier)
        is MusicHomeUiState.Ready -> PullToRefreshBox(
            isRefreshing = current.isRefreshing,
            onRefresh = viewModel::refresh,
            modifier = modifier.fillMaxSize(),
        ) {
            if (current.sections.isEmpty()) {
                MessageState(stringResource(R.string.feature_music_home_empty), icon = Icons.Outlined.MusicNote, onRetry = viewModel::retry)
                return@PullToRefreshBox
            }
            val listState = rememberLazyListState()
            listState.OnNearEnd(threshold = 2, onNearEnd = viewModel::loadMore)
            LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 16.dp)) {
                itemsIndexed(current.sections) { _, section ->
                    MusicShelf(section, onItemClick = onItemClick)
                }
                if (current.continuation != null || current.moreError != null) {
                    item {
                        PagingFooter(isLoading = current.isLoadingMore, error = current.moreError, onRetry = viewModel::loadMore)
                    }
                }
            }
        }
    }
}
