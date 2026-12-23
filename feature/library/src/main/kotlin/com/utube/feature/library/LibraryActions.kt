package com.utube.feature.library

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.utube.core.data.model.Playlist
import com.utube.core.data.model.SavedVideo
import com.utube.core.data.model.toSaved
import com.utube.core.data.repository.FeedMemoryRepository
import com.utube.core.data.repository.HistoryRepository
import com.utube.core.data.repository.PlaylistRepository
import com.utube.core.extractor.model.VideoSummary
import com.utube.core.ui.component.LocalVideoActions
import com.utube.core.ui.component.LocalWatchProgress
import com.utube.core.ui.component.VideoActions
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the app-wide library actions report back, shown as a toast. */
sealed interface LibraryActionResult {
    data class Saved(val playlistName: String?) : LibraryActionResult
    data class Removed(val playlistName: String?) : LibraryActionResult
    data object VideoHidden : LibraryActionResult
    data class ChannelHidden(val channelName: String?) : LibraryActionResult
}

/** App-wide library actions behind every video's ⋮ menu and the watch page's Save button. */
@HiltViewModel
class LibraryActionsViewModel @Inject constructor(
    history: HistoryRepository,
    private val playlists: PlaylistRepository,
    private val memory: FeedMemoryRepository,
) : ViewModel() {
    val progress: StateFlow<Map<String, Float>> = history.progress
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val playlistList: StateFlow<List<Playlist>> = playlists.playlists
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _results = MutableSharedFlow<LibraryActionResult>(extraBufferCapacity = 4)
    val results: SharedFlow<LibraryActionResult> = _results.asSharedFlow()

    fun containing(videoId: String?): Flow<Set<Long>> =
        if (videoId == null) emptyFlow() else playlists.playlistsContaining(videoId)

    fun saveToWatchLater(video: SavedVideo) = add(Playlist.WATCH_LATER_ID, null, video)

    fun notInterested(video: VideoSummary) {
        viewModelScope.launch {
            memory.hideVideo(video.id)
            _results.emit(LibraryActionResult.VideoHidden)
        }
    }

    fun dontRecommendChannel(video: VideoSummary) {
        val channelId = video.channelId ?: return
        viewModelScope.launch {
            memory.hideChannel(channelId)
            _results.emit(LibraryActionResult.ChannelHidden(video.channelName))
        }
    }

    fun toggle(playlist: Playlist, video: SavedVideo, isIn: Boolean) {
        val name = playlist.name.takeUnless { playlist.isWatchLater }
        if (isIn) {
            viewModelScope.launch {
                playlists.remove(playlist.id, video.videoId)
                _results.emit(LibraryActionResult.Removed(name))
            }
        } else {
            add(playlist.id, name, video)
        }
    }

    fun createAndAdd(name: String, video: SavedVideo) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val id = playlists.create(name)
            playlists.add(id, video)
            _results.emit(LibraryActionResult.Saved(name.trim()))
        }
    }

    private fun add(playlistId: Long, name: String?, video: SavedVideo) {
        viewModelScope.launch {
            playlists.add(playlistId, video)
            _results.emit(LibraryActionResult.Saved(name))
        }
    }
}

/**
 * Provides [LocalWatchProgress] and [LocalVideoActions] to [content] and hosts the
 * "Save video to…" sheet. The app shell wraps its whole UI in this.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryActionsHost(
    content: @Composable () -> Unit,
    viewModel: LibraryActionsViewModel = hiltViewModel(),
) {
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    var saving by remember { mutableStateOf<SavedVideo?>(null) }
    val context = LocalContext.current
    val watchLater = stringResource(R.string.feature_library_watch_later)
    val savedTo = stringResource(R.string.feature_library_saved_to)
    val removedFrom = stringResource(R.string.feature_library_removed_from)

    val videoHidden = stringResource(R.string.feature_library_video_hidden)
    val channelHidden = stringResource(R.string.feature_library_channel_hidden)

    LaunchedEffect(viewModel) {
        viewModel.results.collect { result ->
            val text = when (result) {
                is LibraryActionResult.Saved -> savedTo.format(result.playlistName ?: watchLater)
                LibraryActionResult.VideoHidden -> videoHidden
                is LibraryActionResult.ChannelHidden -> channelHidden.format(result.channelName.orEmpty())
                is LibraryActionResult.Removed -> removedFrom.format(result.playlistName ?: watchLater)
            }
            Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
        }
    }

    val actions = remember(viewModel) {
        object : VideoActions {
            override fun saveToWatchLater(video: VideoSummary) = viewModel.saveToWatchLater(video.toSaved())
            override fun saveToPlaylist(video: VideoSummary) {
                saving = video.toSaved()
            }

            override fun notInterested(video: VideoSummary) = viewModel.notInterested(video)
            override fun dontRecommendChannel(video: VideoSummary) = viewModel.dontRecommendChannel(video)
        }
    }

    CompositionLocalProvider(LocalWatchProgress provides progress, LocalVideoActions provides actions) {
        content()
    }

    saving?.let { video ->
        SaveToPlaylistSheet(video = video, viewModel = viewModel, onDismiss = { saving = null })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SaveToPlaylistSheet(video: SavedVideo, viewModel: LibraryActionsViewModel, onDismiss: () -> Unit) {
    val playlists by viewModel.playlistList.collectAsStateWithLifecycle()
    val containing by remember(video.videoId) { viewModel.containing(video.videoId) }.collectAsStateWithLifecycle(emptySet())
    var creating by rememberSaveable { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Text(
            stringResource(R.string.feature_library_save_video_to),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        HorizontalDivider()
        LazyColumn(Modifier.fillMaxWidth()) {
            items(playlists, key = { it.id }) { playlist ->
                val isIn = playlist.id in containing
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.toggle(playlist, video, isIn) }
                        .padding(horizontal = 8.dp),
                ) {
                    Checkbox(checked = isIn, onCheckedChange = { viewModel.toggle(playlist, video, isIn) })
                    Text(playlistName(playlist), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Icon(
                        Icons.Outlined.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = 16.dp),
                    )
                }
            }
        }
        HorizontalDivider()
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clickable { creating = true }
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .navigationBarsPadding(),
        ) {
            Icon(Icons.Filled.Add, contentDescription = null)
            Text(stringResource(R.string.feature_library_new_playlist), style = MaterialTheme.typography.bodyLarge)
        }
    }

    if (creating) {
        NameDialog(
            title = stringResource(R.string.feature_library_new_playlist),
            initial = "",
            onConfirm = { name ->
                viewModel.createAndAdd(name, video)
                creating = false
                onDismiss()
            },
            onDismiss = { creating = false },
        )
    }
}
