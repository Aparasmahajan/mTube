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
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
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
import com.utube.core.data.model.ImportProgress
import com.utube.core.data.model.MusicPlaylist
import com.utube.core.data.repository.AccountRepository
import com.utube.core.data.repository.MusicLibraryRepository
import com.utube.core.data.repository.UserPreferencesRepository
import com.utube.core.extractor.music.MusicExtractor
import com.utube.core.extractor.music.MusicItem
import com.utube.core.ui.component.CategoryChip
import com.utube.core.ui.component.MessageState
import com.utube.core.ui.music.MusicItemRow
import com.utube.core.ui.music.ShelfHeader
import com.utube.core.ui.music.key
import com.utube.core.ui.music.rememberItemClick
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MusicLibraryState(
    val playlists: List<MusicPlaylist> = emptyList(),
    val saved: List<MusicItem> = emptyList(),
    val likedCount: Int = 0,
    /** The signed-in profile's own library on YouTube Music, without what's saved here too. */
    val account: List<MusicItem> = emptyList(),
    val sort: LibrarySort = LibrarySort.RECENT,
    /** Among the playlists, leave out liked songs, downloads, history and most played. */
    val playlistsOnly: Boolean = false,
)

enum class LibrarySort { RECENT, NAME }

@HiltViewModel
class MusicLibraryViewModel @Inject constructor(
    private val library: MusicLibraryRepository,
    private val music: MusicExtractor,
    private val accounts: AccountRepository,
    preferences: UserPreferencesRepository,
) : ViewModel() {

    private val account = MutableStateFlow<List<MusicItem>>(emptyList())
    private val sort = MutableStateFlow(LibrarySort.RECENT)

    init {
        viewModelScope.launch {
            accounts.state.map { it.active?.key }.distinctUntilChanged().collectLatest { profile ->
                account.value = emptyList()
                if (profile == null) return@collectLatest
                account.value = try {
                    music.accountLibrary()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emptyList() // What's kept on the phone is there without it.
                }
            }
        }
    }

    fun setSort(value: LibrarySort) {
        sort.value = value
    }

    val state: StateFlow<MusicLibraryState> = combine(library.playlists, library.saved, library.likedIds, account, sort) { playlists, saved, liked, account, sort ->
        val known = saved.mapTo(HashSet()) { it.key() }
        val others = account.filter { it.key() !in known }
        when (sort) {
            LibrarySort.RECENT -> MusicLibraryState(playlists, saved, liked.size, others, sort)
            LibrarySort.NAME -> MusicLibraryState(
                playlists.sortedBy { it.name.lowercase() },
                saved.sortedBy { it.title.lowercase() },
                liked.size,
                others.sortedBy { it.title.lowercase() },
                sort,
            )
        }
    }.combine(preferences.preferences.map { it.playlistsOnly }.distinctUntilChanged()) { state, playlistsOnly -> state.copy(playlistsOnly = playlistsOnly) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MusicLibraryState())

    fun createPlaylist(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { library.createPlaylist(name) }
    }
}

internal enum class LibraryTab(val label: Int) {
    PLAYLISTS(R.string.feature_music_library_playlists),
    ALBUMS(R.string.feature_music_library_albums),
    ARTISTS(R.string.feature_music_library_artists),
    ;

    fun holds(item: MusicItem): Boolean = when (this) {
        PLAYLISTS -> item is MusicItem.Playlist
        ALBUMS -> item is MusicItem.Album
        ARTISTS -> item is MusicItem.Artist
    }
}

/** The Library tab: liked songs, history, downloads, playlists, and saved albums and artists. */
@Composable
internal fun MusicLibraryScreen(
    onSongList: (Long) -> Unit,
    onDownloads: () -> Unit,
    onImport: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MusicLibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(LibraryTab.PLAYLISTS) }
    var creating by rememberSaveable { mutableStateOf(false) }
    val onItemClick = rememberItemClick(onSong = {})

    Column(modifier.fillMaxSize()) {
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            item {
                val byName = state.sort == LibrarySort.NAME
                CategoryChip(
                    stringResource(R.string.feature_music_library_sort_name),
                    selected = byName,
                    onClick = { viewModel.setSort(if (byName) LibrarySort.RECENT else LibrarySort.NAME) },
                    modifier = Modifier.padding(end = 16.dp),
                )
            }
            items(LibraryTab.entries) { entry ->
                CategoryChip(stringResource(entry.label), selected = entry == tab, onClick = { tab = entry }, modifier = Modifier.padding(end = 8.dp))
            }
        }
        val shown = state.saved.filter(tab::holds)
        val account = state.account.filter(tab::holds)
        if (tab != LibraryTab.PLAYLISTS && shown.isEmpty() && account.isEmpty()) {
            val message = if (tab == LibraryTab.ALBUMS) R.string.feature_music_library_no_albums else R.string.feature_music_library_no_artists
            MessageState(stringResource(message), icon = Icons.Outlined.LibraryMusic)
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (tab == LibraryTab.PLAYLISTS) {
                if (!state.playlistsOnly) {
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
                    item {
                        LibraryRow(
                            Icons.AutoMirrored.Outlined.TrendingUp,
                            stringResource(R.string.feature_music_library_most_played),
                            null,
                            onClick = { onSongList(SongListId.MOST_PLAYED) },
                        )
                    }
                }
                item { LibraryRow(Icons.Outlined.Add, stringResource(R.string.feature_music_library_new_playlist), null, onClick = { creating = true }) }
                item { ImportRow(onImport) }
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
            if (account.isNotEmpty()) {
                item(key = "account") { ShelfHeader(stringResource(R.string.feature_music_library_account)) }
                items(account, key = { "account:${it.key()}" }) { item -> MusicItemRow(item, onClick = { onItemClick(item) }) }
            }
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

/** Shows how far an import is, too. */
@Composable
private fun ImportRow(onClick: () -> Unit, viewModel: ImportViewModel = hiltViewModel()) {
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val now = progress?.let {
        if (it.status == ImportProgress.Status.DONE) stringResource(R.string.feature_music_import_done) else stringResource(R.string.feature_music_import_progress, it.done, it.total)
    }
    LibraryRow(Icons.AutoMirrored.Outlined.PlaylistAdd, stringResource(R.string.feature_music_import), now, onClick)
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
