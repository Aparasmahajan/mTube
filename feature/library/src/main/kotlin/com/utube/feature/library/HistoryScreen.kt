package com.utube.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.History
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utube.core.data.model.toSummary
import com.utube.core.ui.component.LoadingState
import com.utube.core.ui.component.PillButton
import com.utube.core.ui.component.PlaceholderScreen
import com.utube.core.ui.component.VideoListItem

@Composable
internal fun HistoryScreen(
    onVideoClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HistoryViewModel = hiltViewModel(),
) {
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    val paused by viewModel.isPaused.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }

    LazyColumn(modifier.fillMaxSize()) {
        item(key = "actions") {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    PillButton(onClick = { confirmClear = true }) {
                        Text(
                            stringResource(R.string.feature_library_clear_history),
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
                item {
                    PillButton(onClick = { viewModel.setPaused(!paused) }) {
                        Text(
                            stringResource(if (paused) R.string.feature_library_resume_history else R.string.feature_library_pause_history),
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }
        when (val list = entries) {
            null -> item(key = "loading") { LoadingState(Modifier.padding(32.dp)) }
            else -> {
                if (list.isEmpty()) {
                    item(key = "empty") {
                        PlaceholderScreen(
                            title = stringResource(R.string.feature_library_history),
                            description = stringResource(if (paused) R.string.feature_library_history_paused else R.string.feature_library_history_empty),
                            icon = Icons.Outlined.History,
                            modifier = Modifier.fillMaxWidth().padding(top = 48.dp),
                        )
                    }
                }
                items(list, key = { it.video.videoId }) { entry ->
                    RowWithMenu(
                        onRemove = { viewModel.remove(entry.video.videoId) },
                        removeLabel = stringResource(R.string.feature_library_remove_history),
                    ) {
                        VideoListItem(entry.video.toSummary(), onClick = { onVideoClick(entry.video.videoId) }, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.feature_library_clear_history_title)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    viewModel.clear()
                }) { Text(stringResource(R.string.feature_library_clear)) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
}

/** A list row with a ⋮ menu holding one remove action. */
@Composable
internal fun RowWithMenu(onRemove: () -> Unit, removeLabel: String, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
        content()
        var open by remember { mutableStateOf(false) }
        Box {
            IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.feature_library_more)) }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(text = { Text(removeLabel) }, onClick = {
                    open = false
                    onRemove()
                })
            }
        }
    }
}
