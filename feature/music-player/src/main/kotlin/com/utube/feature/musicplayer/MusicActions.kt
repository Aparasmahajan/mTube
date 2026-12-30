package com.utube.feature.musicplayer

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utube.core.ui.music.LocalLikedSongs
import com.utube.core.ui.music.LocalSongActions

/**
 * Wraps the music app: provides the ⋮ menu's actions to every screen, shows the "Save to playlist"
 * sheet, and reports confirmations and playback problems as toasts.
 */
@Composable
fun MusicActionsHost(content: @Composable () -> Unit, viewModel: MusicPlayerViewModel = hiltViewModel()) {
    val context = LocalContext.current
    LaunchedEffect(viewModel) {
        viewModel.errors.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            val text = when (message) {
                QueueMessage.PLAY_NEXT -> R.string.feature_music_player_added_next
                QueueMessage.ADDED -> R.string.feature_music_player_added_queue
                QueueMessage.RADIO -> R.string.feature_music_player_radio_started
                QueueMessage.DOWNLOADING -> R.string.feature_music_player_downloading
                QueueMessage.LIKED -> R.string.feature_music_player_liked
                QueueMessage.DISLIKED -> R.string.feature_music_player_disliked
                QueueMessage.QUEUE_SAVED -> R.string.feature_music_player_queue_saved
            }
            Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
        }
    }
    val liked by viewModel.likedIds.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalSongActions provides viewModel, LocalLikedSongs provides liked, content = content)

    val saving by viewModel.saving.collectAsStateWithLifecycle()
    saving?.let { SaveSheet(it, viewModel) }
}

/** The phone's playlists, ticked where the song is in them, and a new one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SaveSheet(saving: SavingSong, viewModel: MusicPlayerViewModel) {
    var naming by rememberSaveable { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = viewModel::doneSaving) {
        Column(Modifier.navigationBarsPadding()) {
            Text(
                stringResource(com.utube.core.ui.R.string.core_ui_save_playlist),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            val colors = ListItemDefaults.colors(containerColor = Color.Transparent)
            LazyColumn {
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.feature_music_player_new_playlist)) },
                        leadingContent = { Icon(Icons.Outlined.Add, contentDescription = null) },
                        colors = colors,
                        modifier = Modifier.clickable { naming = true },
                    )
                }
                items(saving.playlists, key = { it.id }) { playlist ->
                    val isIn = playlist.id in saving.containing
                    ListItem(
                        headlineContent = { Text(playlist.name) },
                        trailingContent = { Checkbox(isIn, onCheckedChange = null) },
                        colors = colors,
                        modifier = Modifier.toggleable(isIn, role = Role.Checkbox) { viewModel.setInPlaylist(playlist.id, it) },
                    )
                }
            }
        }
    }
    if (naming) NewPlaylistDialog(R.string.feature_music_player_new_playlist, viewModel::saveToNewPlaylist, onDismiss = { naming = false })
}

/** Asks for a new playlist's name. */
@Composable
internal fun NewPlaylistDialog(title: Int, onCreate: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(stringResource(R.string.feature_music_player_playlist_name)) })
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    onDismiss()
                    onCreate(name)
                },
            ) { Text(stringResource(R.string.feature_music_player_create)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}
