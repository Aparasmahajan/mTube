package com.utube.feature.albumsartists

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.utube.core.data.repository.MusicLibraryRepository
import com.utube.core.download.DownloadManager
import com.utube.core.extractor.music.MusicItem
import com.utube.core.player.music.MusicController
import com.utube.core.player.music.toTrack
import com.utube.core.ui.component.LoadingState
import com.utube.core.ui.component.MessageState
import com.utube.core.ui.music.SongRow
import com.utube.feature.albumsartists.navigation.LIST_ID_ARG
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The lists that aren't playlists; positive ids are playlists. */
internal object SongListId {
    const val LIKED = -1L
    const val HISTORY = -2L
    const val MOST_PLAYED = -3L
}

/** [name] is null for the built-in lists, and once a playlist is deleted. */
data class SongListState(val isLoading: Boolean = true, val name: String? = null, val songs: List<MusicItem.Song> = emptyList())

@HiltViewModel
class SongListViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val library: MusicLibraryRepository,
    private val player: MusicController,
    private val downloads: DownloadManager,
) : ViewModel() {

    val listId: Long = checkNotNull(savedStateHandle[LIST_ID_ARG]) { "Song list without an id" }

    private val songs = when (listId) {
        SongListId.LIKED -> library.likedSongs
        SongListId.HISTORY -> library.history
        SongListId.MOST_PLAYED -> library.mostPlayed
        else -> library.playlistSongs(listId)
    }

    val state: StateFlow<SongListState> = combine(songs, library.playlists) { songs, playlists ->
        SongListState(isLoading = false, name = playlists.firstOrNull { it.id == listId }?.name, songs = songs)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SongListState())

    val download: StateFlow<CollectionDownload> = collectionDownload(downloads, songs, viewModelScope)

    /** Saves every song for offline listening, in a folder called [folder]. */
    fun downloadAll(folder: String) {
        val songs = state.value.songs
        viewModelScope.launch { songs.forEach { downloads.startSong(it.toTrack(), folder) } }
    }

    fun play(index: Int = 0, shuffle: Boolean = false) {
        val tracks = state.value.songs.map { it.toTrack() }
        if (tracks.isNotEmpty()) player.play(tracks, index, shuffle)
    }

    /** Takes [song] out of this list. */
    fun remove(song: MusicItem.Song) {
        viewModelScope.launch {
            when (listId) {
                SongListId.LIKED -> library.setLiked(song, false)
                SongListId.HISTORY, SongListId.MOST_PLAYED -> library.removeFromHistory(song.videoId)
                else -> library.removeFromPlaylist(listId, song.videoId)
            }
        }
    }

    fun rename(name: String) {
        if (name.isNotBlank()) viewModelScope.launch { library.renamePlaylist(listId, name) }
    }

    fun delete() {
        viewModelScope.launch { library.deletePlaylist(listId) }
    }

    fun clearHistory() {
        viewModelScope.launch { library.clearHistory() }
    }
}

/** Liked songs, history, the most played songs, or one of the phone's playlists. */
@Composable
internal fun SongListScreen(onDeleted: () -> Unit, modifier: Modifier = Modifier, viewModel: SongListViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val download by viewModel.download.collectAsStateWithLifecycle()
    val title = when (viewModel.listId) {
        SongListId.LIKED -> stringResource(R.string.feature_music_library_liked)
        SongListId.HISTORY -> stringResource(R.string.feature_music_library_history)
        SongListId.MOST_PLAYED -> stringResource(R.string.feature_music_library_most_played)
        else -> state.name.orEmpty()
    }
    if (state.isLoading) return LoadingState(modifier)
    // Liked songs have "Remove from liked songs" in the menu already.
    val removeLabel = when (viewModel.listId) {
        SongListId.LIKED -> null
        SongListId.HISTORY, SongListId.MOST_PLAYED -> stringResource(R.string.feature_music_library_remove_history)
        else -> stringResource(R.string.feature_music_library_remove_playlist)
    }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Column(Modifier.padding(start = 16.dp, end = 4.dp, bottom = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    if (viewModel.listId > 0 || viewModel.listId == SongListId.HISTORY) ListMenu(title, viewModel, onDeleted)
                }
                Text(songCount(state.songs.size), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (state.songs.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp)) {
                        ActionButton(Icons.Filled.PlayArrow, R.string.feature_music_play, primary = true, onClick = { viewModel.play() })
                        ActionButton(Icons.Outlined.Shuffle, R.string.feature_music_shuffle, primary = false, onClick = { viewModel.play(shuffle = true) })
                        // History never stands still: nothing to keep as a whole.
                        if (viewModel.listId != SongListId.HISTORY) CollectionDownloadButton(download, onDownload = { viewModel.downloadAll(title) })
                    }
                    if (download.isDownloading) {
                        Text(
                            stringResource(R.string.feature_music_downloading_count, download.saved, download.total),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }
        }
        if (state.songs.isEmpty()) {
            item {
                val message = when (viewModel.listId) {
                    SongListId.LIKED -> R.string.feature_music_library_no_likes
                    SongListId.HISTORY -> R.string.feature_music_library_no_history
                    SongListId.MOST_PLAYED -> R.string.feature_music_library_no_most_played
                    else -> R.string.feature_music_library_no_songs
                }
                Box(Modifier.fillMaxWidth().padding(top = 48.dp)) {
                    MessageState(stringResource(message), Modifier.fillMaxWidth(), icon = Icons.Outlined.MusicNote)
                }
            }
        }
        itemsIndexed(state.songs, key = { _, song -> song.videoId }) { index, song ->
            SongRow(
                song,
                onClick = { viewModel.play(index) },
                modifier = Modifier.animateItem(),
                removeLabel = removeLabel,
                onRemove = { viewModel.remove(song) },
            )
        }
    }
}

@Composable
private fun ListMenu(name: String, viewModel: SongListViewModel, onDeleted: () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Outlined.MoreVert, stringResource(com.utube.core.ui.R.string.core_ui_more_options)) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            @Composable
            fun entry(label: Int, action: () -> Unit) = DropdownMenuItem(
                text = { Text(stringResource(label)) },
                onClick = {
                    open = false
                    action()
                },
            )
            if (viewModel.listId == SongListId.HISTORY) {
                entry(R.string.feature_music_library_clear_history, viewModel::clearHistory)
            } else {
                entry(R.string.feature_music_library_rename) { renaming = true }
                entry(R.string.feature_music_library_delete) { deleting = true }
            }
        }
    }
    if (renaming) {
        NameDialog(
            title = R.string.feature_music_library_rename,
            confirm = R.string.feature_music_library_rename,
            onDismiss = { renaming = false },
            onConfirm = viewModel::rename,
            initial = name,
        )
    }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text(stringResource(R.string.feature_music_library_delete)) },
            text = { Text(stringResource(R.string.feature_music_library_delete_text, name)) },
            confirmButton = {
                TextButton(onClick = {
                    deleting = false
                    viewModel.delete()
                    onDeleted()
                }) { Text(stringResource(R.string.feature_music_library_delete)) }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
}
