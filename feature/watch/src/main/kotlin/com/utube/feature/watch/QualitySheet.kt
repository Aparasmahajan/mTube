package com.utube.feature.watch

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.utube.core.extractor.model.SubtitleTrack
import com.utube.core.player.QualityState
import com.utube.core.player.SLEEP_TIMER_MINUTES
import com.utube.core.player.SleepTimer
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
internal fun CaptionsSheet(state: CaptionsState, onSelect: (SubtitleTrack?) -> Unit, onDismiss: () -> Unit) {
    ChoiceSheet(stringResource(R.string.feature_watch_captions), onDismiss) {
        item { QualityRow(stringResource(R.string.feature_watch_off), selected = state.selected == null, onClick = { onSelect(null) }) }
        items(state.tracks) { track -> QualityRow(track.name, selected = state.selected == track, onClick = { onSelect(track) }) }
    }
}

@Composable
internal fun SleepTimerSheet(selected: SleepTimer?, onSelect: (SleepTimer?) -> Unit, onDismiss: () -> Unit) {
    val options = listOf(null) + SLEEP_TIMER_MINUTES.map(SleepTimer::After) + SleepTimer.EndOfVideo
    ChoiceSheet(stringResource(R.string.feature_watch_sleep_timer), onDismiss) {
        items(options) { option -> QualityRow(sleepTimerLabel(option), selected = selected == option, onClick = { onSelect(option) }) }
    }
}

@Composable
internal fun sleepTimerLabel(timer: SleepTimer?): String = when (timer) {
    null -> stringResource(R.string.feature_watch_off)
    is SleepTimer.After -> pluralStringResource(R.plurals.feature_watch_minutes, timer.minutes, timer.minutes)
    SleepTimer.EndOfVideo -> stringResource(R.string.feature_watch_sleep_end_of_video)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChoiceSheet(title: String, onDismiss: () -> Unit, options: LazyListScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
        LazyColumn(Modifier.navigationBarsPadding(), content = options)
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
