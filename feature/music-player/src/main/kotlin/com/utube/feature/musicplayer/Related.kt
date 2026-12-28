package com.utube.feature.musicplayer

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.utube.core.extractor.music.BrowseTarget
import com.utube.core.extractor.music.MusicExtractor
import com.utube.core.extractor.music.MusicItem
import com.utube.core.extractor.music.MusicSection
import com.utube.core.player.music.MusicController
import com.utube.core.player.music.toTrack
import com.utube.core.ui.component.ErrorState
import com.utube.core.ui.component.LoadingState
import com.utube.core.ui.component.MessageState
import com.utube.core.ui.music.LocalMusicNavigator
import com.utube.core.ui.music.MusicNavigator
import com.utube.core.ui.music.MusicShelf
import com.utube.core.ui.music.rememberItemClick
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update

sealed interface RelatedState {
    data object Loading : RelatedState
    data class Error(val error: Throwable) : RelatedState
    data class Ready(val sections: List<MusicSection>) : RelatedState
}

/** What goes with the playing song: similar songs, playlists and artists. Looked up only while it's shown. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class RelatedViewModel @Inject constructor(
    private val controller: MusicController,
    private val music: MusicExtractor,
) : ViewModel() {

    private val attempts = MutableStateFlow(0)

    val state: StateFlow<RelatedState> = combine(controller.state.map { it.current?.videoId }, attempts, ::Pair)
        .distinctUntilChanged()
        .transformLatest { (videoId, _) ->
            emit(RelatedState.Loading)
            if (videoId == null) return@transformLatest
            emit(
                try {
                    RelatedState.Ready(music.related(videoId))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    RelatedState.Error(e)
                },
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RelatedState.Loading)

    fun retry() = attempts.update { it + 1 }

    fun play(song: MusicItem.Song) = controller.startRadio(song.toTrack())
}

/** The player's Related tab. [onLeave] makes way for a page opened from here. */
@Composable
internal fun Related(onLeave: () -> Unit, modifier: Modifier = Modifier, viewModel: RelatedViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navigator = LocalMusicNavigator.current
    val leaving = remember(navigator, onLeave) { navigator?.let { LeavingNavigator(it, onLeave) } }
    CompositionLocalProvider(LocalMusicNavigator provides leaving) {
        when (val current = state) {
            RelatedState.Loading -> LoadingState(modifier)
            is RelatedState.Error -> ErrorState(current.error, onRetry = viewModel::retry, modifier = modifier)
            is RelatedState.Ready -> if (current.sections.isEmpty()) {
                MessageState(stringResource(R.string.feature_music_player_no_related), modifier)
            } else {
                val onItemClick = rememberItemClick(viewModel::play)
                LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                    items(current.sections) { section -> MusicShelf(section, onItemClick) }
                }
            }
        }
    }
}

private class LeavingNavigator(private val navigator: MusicNavigator, private val onLeave: () -> Unit) : MusicNavigator {
    private fun leaveFor(open: () -> Unit) {
        onLeave()
        open()
    }

    override fun openAlbum(browseId: String) = leaveFor { navigator.openAlbum(browseId) }
    override fun openArtist(browseId: String) = leaveFor { navigator.openArtist(browseId) }
    override fun openPlaylist(browseId: String) = leaveFor { navigator.openPlaylist(browseId) }
    override fun openMore(target: BrowseTarget) = leaveFor { navigator.openMore(target) }
}
