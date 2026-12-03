package com.utube.feature.watch

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.utube.core.player.QualityState
import com.utube.core.player.VideoQuality

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QualitySheet(
    state: QualityState,
    onSelect: (VideoQuality?) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(
            text = stringResource(R.string.feature_watch_quality),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        )
        LazyColumn(Modifier.navigationBarsPadding()) {
            item {
                QualityRow(
                    label = state.playing?.let { stringResource(R.string.feature_watch_quality_auto_playing, it.label) }
                        ?: stringResource(R.string.feature_watch_quality_auto),
                    selected = state.selected == null,
                    onClick = { onSelect(null) },
                )
            }
            items(state.available, key = { it.label }) { quality ->
                QualityRow(quality.label, selected = state.selected == quality, onClick = { onSelect(quality) })
            }
        }
    }
}

@Composable
private fun QualityRow(label: String, selected: Boolean, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(label) },
        leadingContent = { RadioButton(selected = selected, onClick = null) },
        modifier = Modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
    )
}
