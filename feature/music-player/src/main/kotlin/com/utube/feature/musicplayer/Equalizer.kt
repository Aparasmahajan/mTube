package com.utube.feature.musicplayer

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utube.core.player.music.EqualizerState
import com.utube.core.player.music.MusicEqualizer
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow

@HiltViewModel
internal class EqualizerViewModel @Inject constructor(private val equalizer: MusicEqualizer) : ViewModel() {
    val state: StateFlow<EqualizerState?> = equalizer.state
    fun setEnabled(enabled: Boolean) = equalizer.setEnabled(enabled)
    fun usePreset(index: Int) = equalizer.usePreset(index)
    fun setBandLevel(band: Int, level: Int) = equalizer.setBandLevel(band, level)
}

/** The music equalizer: on/off, the device's presets, and a slider per band. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EqualizerSheet(onDismiss: () -> Unit, viewModel: EqualizerViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        ) {
            val current = state
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.feature_music_player_equalizer),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                if (current != null) Switch(checked = current.enabled, onCheckedChange = viewModel::setEnabled)
            }
            if (current == null) {
                Text(
                    stringResource(R.string.feature_music_player_equalizer_unavailable),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 16.dp),
                )
                return@Column
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .padding(top = 12.dp)
                    .horizontalScroll(rememberScrollState()),
            ) {
                FilterChip(
                    selected = current.preset == null,
                    onClick = {},
                    enabled = current.enabled,
                    label = { Text(stringResource(R.string.feature_music_player_equalizer_custom)) },
                )
                current.presets.forEachIndexed { index, name ->
                    FilterChip(
                        selected = current.preset == index,
                        onClick = { viewModel.usePreset(index) },
                        enabled = current.enabled,
                        label = { Text(name) },
                    )
                }
            }

            current.bands.forEachIndexed { band, value ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    Text(frequencyLabel(value.centerHz), style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(64.dp))
                    Slider(
                        value = value.level.toFloat(),
                        onValueChange = { viewModel.setBandLevel(band, it.toInt()) },
                        valueRange = current.minLevel.toFloat()..current.maxLevel.toFloat(),
                        enabled = current.enabled,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        String.format(Locale.US, "%+.0f dB", value.level / 100f),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .width(48.dp),
                    )
                }
            }
        }
    }
}

/** "60 Hz", "910 Hz", "3.6 kHz", "14 kHz". */
internal fun frequencyLabel(hz: Int): String = when {
    hz < 1_000 -> "$hz Hz"
    hz < 10_000 -> String.format(Locale.US, "%.1f kHz", hz / 1000f).replace(".0 kHz", " kHz")
    else -> "${hz / 1000} kHz"
}
