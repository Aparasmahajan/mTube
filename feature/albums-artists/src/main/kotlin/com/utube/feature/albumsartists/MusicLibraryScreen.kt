package com.utube.feature.albumsartists

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DownloadForOffline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import com.utube.core.data.model.MusicPlaylist
import com.utube.core.data.repository.MusicLibraryRepository
import com.utube.core.extractor.music.MusicItem
import com.utube.core.ui.component.CategoryChip
import com.utube.core.ui.component.MessageState
import com.utube.core.ui.music.MusicItemRow
import com.utube.core.ui.music.key
import com.utube.core.ui.music.rememberItemClick
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MusicLibraryState(
    val playlists: List<MusicPlaylist> = emptyList(),
    val saved: List<MusicItem> = emptyList(),
    val likedCount: Int = 0,
)

@HiltViewModel
class MusicLibraryViewModel @Inject constructor(private val library: MusicLibraryRepository) : ViewModel() {

    val state: StateFlow<MusicLibraryState> = combine(library.playlists, library.saved, library.likedIds) { playlists, saved, liked ->
        MusicLibraryState(playlists, saved, liked.size)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MusicLibraryState())

    fun createPlaylist(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { library.createPlaylist(name) }
    }
}

internal enum class LibraryTab(val label: Int) {
    PLAYLISTS(R.string.feature_music_library_playlists),
    ALBUMS(R.string.feature_music_library_albums),
    ARTISTS(R.string.feature_music_library_artists),
}

/** The Library tab: liked songs, history, downloads, playlists, and saved albums and artists. */
@Composable
internal fun MusicLibraryScreen(
    onSongList: (Long) -> Unit,
    onDownloads: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MusicLibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(LibraryTab.PLAYLISTS) }
    var creating by rememberSaveable { mutableStateOf(false) }
    val onItemClick = rememberItemClick(onSong = {})

    Column(modifier.fillMaxSize()) {
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            items(LibraryTab.entries) { entry ->
                CategoryChip(stringResource(entry.label), selected = entry == tab, onClick = { tab = entry }, modifier = Modifier.padding(end = 8.dp))
            }
        }
        val shown = state.saved.filter {
            when (tab) {
                LibraryTab.PLAYLISTS -> it is MusicItem.Playlist
                LibraryTab.ALBUMS -> it is MusicItem.Album
                LibraryTab.ARTISTS -> it is MusicItem.Artist
            }
        }
        if (tab != LibraryTab.PLAYLISTS && shown.isEmpty()) {
            val message = if (tab == LibraryTab.ALBUMS) R.string.feature_music_library_no_albums else R.string.feature_music_library_no_artists
            MessageState(stringResource(message), icon = Icons.Outlined.LibraryMusic)
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (tab == LibraryTab.PLAYLISTS) {
                item {
                    LibraryRow(
                        Icons.Filled.ThumbUp,
                        stringResource(R.string.feature_music_library_liked),
                        songCount(state.likedCount),
                        onClick = { onSongList(SongListId.LIKED) },
                    )
                }
                item { LibraryRow(Icons.Outlined.DownloadForOffline, stringResource(R.string.feature_music_library_downloads), null, onDownloads) }
                item {
                    LibraryRow(
                        Icons.Outlined.History,
                        stringResource(R.string.feature_music_library_history),
                        null,
                        onClick = { onSongList(SongListId.HISTORY) },
                    )
                }
                item { LibraryRow(Icons.Outlined.Add, stringResource(R.string.feature_music_library_new_playlist), null, onClick = { creating = true }) }
                items(state.playlists, key = { "local:${it.id}" }) { playlist ->
                    LibraryRow(
                        Icons.Outlined.MusicNote,
                        playlist.name,
                        songCount(playlist.songCount),
                        onClick = { onSongList(playlist.id) },
                        artworkUrl = playlist.artworkUrl,
                    )
                }
            }
            items(shown, key = { it.key() }) { item -> MusicItemRow(item, onClick = { onItemClick(item) }) }
        }
    }

    if (creating) {
        NameDialog(
            title = R.string.feature_music_library_new_playlist,
            confirm = R.string.feature_music_library_create,
            onDismiss = { creating = false },
            onConfirm = viewModel::createPlaylist,
        )
    }
}

@Composable
internal fun songCount(count: Int): String = pluralStringResource(R.plurals.feature_music_library_songs, count, count)

@Composable
private fun LibraryRow(icon: ImageVector, title: String, subtitle: String?, onClick: () -> Unit, artworkUrl: String? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            if (artworkUrl != null) AsyncImage(artworkUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Column(Modifier.padding(start = 16.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Asks for a playlist's name. */
@Composable
internal fun NameDialog(title: Int, confirm: Int, onDismiss: () -> Unit, onConfirm: (String) -> Unit, initial: String = "") {
    var name by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            OutlinedTextField(name, onValueChange = { name = it }, singleLine = true, label = { Text(stringResource(R.string.feature_music_library_name)) })
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    onDismiss()
                    onConfirm(name)
                },
            ) { Text(stringResource(confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}
