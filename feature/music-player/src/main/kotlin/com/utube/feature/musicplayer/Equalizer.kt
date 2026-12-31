package com.utube.feature.musicplayer

import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utube.core.data.model.EqualizerSettings
import com.utube.core.player.music.EqualizerPreset
import com.utube.core.player.music.MusicEqualizer
import com.utube.core.player.music.responseDb
import com.utube.core.ui.component.quietSliderColors
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Locale
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.StateFlow

@HiltViewModel
internal class EqualizerViewModel @Inject constructor(private val equalizer: MusicEqualizer) : ViewModel() {
    val state: StateFlow<EqualizerSettings> = equalizer.state

    fun setEnabled(enabled: Boolean) = equalizer.change { it.copy(enabled = enabled) }
    fun use(preset: EqualizerPreset) = equalizer.change { it.copy(gains = preset.gains, preset = preset.name) }
    fun use(preset: EqualizerSettings.SavedPreset) = equalizer.change { it.copy(gains = preset.gains, preset = preset.name) }
    fun setBassBoost(percent: Int) = equalizer.change { it.copy(bassBoost = percent.coerceIn(0, 100)) }
    fun setSurround(percent: Int) = equalizer.change { it.copy(surround = percent.coerceIn(0, 100)) }

    /** Half-decibel steps, so a band can be put back to exactly nothing. */
    fun setGain(band: Int, gain: Float) = equalizer.change { settings ->
        val stepped = (gain * 2).roundToInt() / 2f
        if (settings.gains[band] == stepped) settings else settings.copy(gains = settings.gains.toMutableList().also { it[band] = stepped }, preset = null)
    }

    fun reset() = equalizer.change { it.copy(gains = EqualizerSettings.FLAT, preset = EqualizerPreset.FLAT.name, bassBoost = 0, surround = 0) }

    /** Keeps the bands under [name]; an own preset of that name is replaced. False: the name is taken by a built-in one. */
    fun save(name: String): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || EqualizerPreset.entries.any { it.name == trimmed }) return false
        equalizer.change { settings ->
            settings.copy(saved = settings.saved.filter { it.name != trimmed } + EqualizerSettings.SavedPreset(trimmed, settings.gains), preset = trimmed)
        }
        return true
    }

    fun delete(name: String) = equalizer.change { settings ->
        settings.copy(saved = settings.saved.filter { it.name != name }, preset = settings.preset.takeIf { it != name })
    }

    fun systemPanel() = equalizer.systemPanel()
}

/** The music equalizer as a sheet of its own, for the settings. */
@Composable
fun MusicEqualizerSheet(onDismiss: () -> Unit) = EqualizerSheet(onDismiss)

/** On/off, presets, the curve to pull into shape, bass boost and surround. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EqualizerSheet(onDismiss: () -> Unit, viewModel: EqualizerViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var naming by rememberSaveable { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 24.dp)) {
                val title = stringResource(R.string.feature_music_player_equalizer)
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                Switch(state.enabled, onCheckedChange = viewModel::setEnabled, modifier = Modifier.semantics { contentDescription = title })
            }
            Presets(state, viewModel)
            Curve(state, viewModel::setGain, Modifier.padding(horizontal = 16.dp))
            Amount(R.string.feature_music_player_equalizer_bass, state.bassBoost, state.enabled, viewModel::setBassBoost)
            Amount(R.string.feature_music_player_equalizer_surround, state.surround, state.enabled, viewModel::setSurround)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                TextButton(onClick = viewModel::reset, enabled = state.enabled) { Text(stringResource(R.string.feature_music_player_equalizer_reset)) }
                val own = state.saved.firstOrNull { it.name == state.preset }
                if (own != null) {
                    TextButton(onClick = { viewModel.delete(own.name) }, enabled = state.enabled) {
                        Text(stringResource(R.string.feature_music_player_equalizer_delete))
                    }
                } else {
                    TextButton(onClick = { naming = true }, enabled = state.enabled && state.shownPreset == null) {
                        Text(stringResource(R.string.feature_music_player_equalizer_save))
                    }
                }
            }
            PhoneEffects(viewModel)
        }
    }
    if (naming) SavePresetDialog(viewModel::save, onDismiss = { naming = false })
}

/** Null for a curve of the listener's own. One nobody has touched yet is flat. */
private val EqualizerSettings.shownPreset: String?
    get() = preset ?: EqualizerPreset.FLAT.name.takeIf { gains == EqualizerSettings.FLAT }

@Composable
private fun Presets(state: EqualizerSettings, viewModel: EqualizerViewModel) {
    val list = rememberLazyListState()
    // "Custom" appears at the start, which may be out of sight.
    LaunchedEffect(state.shownPreset == null) { if (state.shownPreset == null) list.scrollToItem(0) }
    LazyRow(
        state = list,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
    ) {
        if (state.shownPreset == null) {
            item { FilterChip(true, onClick = {}, enabled = state.enabled, label = { Text(stringResource(R.string.feature_music_player_equalizer_custom)) }) }
        }
        items(state.saved, key = { "own:${it.name}" }) { preset ->
            FilterChip(state.shownPreset == preset.name, onClick = { viewModel.use(preset) }, enabled = state.enabled, label = { Text(preset.name) })
        }
        items(EqualizerPreset.entries, key = { it.name }) { preset ->
            FilterChip(state.shownPreset == preset.name, onClick = { viewModel.use(preset) }, enabled = state.enabled, label = { Text(stringResource(preset.label)) })
        }
    }
}

/**
 * What the equalizer does to the sound, from low to high, with a handle per band. Touching anywhere
 * takes the nearest band's handle along. For screen readers every band is a slider.
 */
@Composable
private fun Curve(state: EqualizerSettings, onGain: (Int, Float) -> Unit, modifier: Modifier) {
    val bands = EqualizerSettings.BANDS_HZ
    val setGain by rememberUpdatedState(onGain)
    val color = if (state.enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val lines = MaterialTheme.colorScheme.outlineVariant
    val surface = MaterialTheme.colorScheme.surfaceContainerLow
    // The curve is worked out again only when it changes, not with every frame.
    val curve = remember(state.gains, state.bassBoost) {
        List(CURVE_POINTS + 1) { state.responseDb(bands.first() * 2.0.pow((it.toDouble() / CURVE_POINTS * bands.size) - 0.5)) }
    }
    Column(modifier.fillMaxWidth()) {
        Row {
            state.gains.forEach { gain ->
                Text(
                    if (gain == 0f) "0" else String.format(Locale.getDefault(), if (gain % 1f == 0f) "%+.0f" else "%+.1f", gain),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (gain == 0f || !state.enabled) quiet else color,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(200.dp)
                .then(
                    if (!state.enabled) Modifier else Modifier.pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            val band = (down.position.x / size.width * bands.size).toInt().coerceIn(bands.indices)
                            // From here on the finger is the handle's: neither the page nor the sheet moves with it.
                            down.consume()
                            var y = down.position.y
                            setGain(band, gainAt(y / size.height))
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                y += change.positionChange().y
                                change.consume()
                                setGain(band, gainAt(y / size.height))
                            }
                        }
                    },
                ),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                fun y(db: Float) = size.height * partAt(db)
                listOf(-EqualizerSettings.MAX_GAIN_DB, -6f, 0f, 6f, EqualizerSettings.MAX_GAIN_DB).forEach { db ->
                    drawLine(lines, Offset(0f, y(db)), Offset(size.width, y(db)), strokeWidth = if (db == 0f) 1.5.dp.toPx() else 0.5.dp.toPx())
                }
                val path = Path()
                curve.forEachIndexed { index, db ->
                    val x = size.width * index / CURVE_POINTS
                    if (index == 0) path.moveTo(x, y(db)) else path.lineTo(x, y(db))
                }
                val area = Path().apply {
                    addPath(path)
                    lineTo(size.width, size.height)
                    lineTo(0f, size.height)
                    close()
                }
                drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.35f), color.copy(alpha = 0.02f))))
                drawPath(path, color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
                state.gains.forEachIndexed { band, gain ->
                    val center = Offset(size.width * (band + 0.5f) / bands.size, y(gain))
                    drawCircle(color, 8.dp.toPx(), center)
                    drawCircle(surface, 4.dp.toPx(), center)
                }
            }
            Row(Modifier.fillMaxSize()) {
                bands.forEachIndexed { band, hz ->
                    val gain = state.gains[band]
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .semantics {
                                contentDescription = frequencyLabel(hz)
                                stateDescription = String.format(Locale.getDefault(), "%+.1f dB", gain)
                                progressBarRangeInfo = ProgressBarRangeInfo(gain, -EqualizerSettings.MAX_GAIN_DB..EqualizerSettings.MAX_GAIN_DB, BAND_STEPS)
                                if (state.enabled) {
                                    setProgress {
                                        setGain(band, it)
                                        true
                                    }
                                } else {
                                    disabled()
                                }
                            },
                    )
                }
            }
        }
        Row(Modifier.padding(top = 4.dp)) {
            bands.forEach { hz ->
                Text(
                    if (hz < 1_000) "$hz" else "${hz / 1_000}k",
                    style = MaterialTheme.typography.labelSmall,
                    color = quiet,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    // The sliders above say it in full.
                    modifier = Modifier
                        .weight(1f)
                        .clearAndSetSemantics {},
                )
            }
        }
    }
}

/** Where on the curve's height a gain is, from 0 at the top. There's some room beyond the most a band can do. */
private fun partAt(db: Float): Float = (0.5f - db / (2 * CURVE_RANGE_DB)).coerceIn(0f, 1f)

internal fun gainAt(part: Float): Float {
    val gain = ((0.5f - part) * 2 * CURVE_RANGE_DB).coerceIn(-EqualizerSettings.MAX_GAIN_DB, EqualizerSettings.MAX_GAIN_DB)
    // The middle holds on a little, so a band is easily put back.
    return if (abs(gain) < 0.6f) 0f else gain
}

@Composable
private fun Amount(label: Int, percent: Int, enabled: Boolean, onChange: (Int) -> Unit) {
    val text = stringResource(label)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 24.dp)) {
        Text(text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(96.dp))
        Slider(
            value = percent.toFloat(),
            onValueChange = { onChange(it.roundToInt()) },
            valueRange = 0f..100f,
            enabled = enabled,
            colors = quietSliderColors(),
            modifier = Modifier
                .weight(1f)
                .semantics { contentDescription = text },
        )
        Text(
            "$percent%",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
            modifier = Modifier.width(48.dp),
        )
    }
}

/** Opens Dolby Atmos and the like, on phones that have something of the kind. */
@Composable
private fun PhoneEffects(viewModel: EqualizerViewModel) {
    val context = LocalContext.current
    // The panel asks who's calling, which only a start for a result tells it.
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {}
    TextButton(
        onClick = {
            try {
                launcher.launch(viewModel.systemPanel())
            } catch (e: ActivityNotFoundException) {
                Toast.makeText(context, R.string.feature_music_player_equalizer_no_phone_effects, Toast.LENGTH_SHORT).show()
            }
        },
        modifier = Modifier.padding(horizontal = 12.dp),
    ) { Text(stringResource(R.string.feature_music_player_equalizer_phone_effects)) }
}

@Composable
private fun SavePresetDialog(onSave: (String) -> Boolean, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.feature_music_player_equalizer_save)) },
        text = {
            OutlinedTextField(name, { name = it.take(30) }, singleLine = true, label = { Text(stringResource(R.string.feature_music_player_playlist_name)) })
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { if (onSave(name)) onDismiss() }) {
                Text(stringResource(R.string.feature_music_player_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}

private val EqualizerPreset.label: Int
    get() = when (this) {
        EqualizerPreset.FLAT -> R.string.feature_music_player_preset_flat
        EqualizerPreset.BASS_BOOSTER -> R.string.feature_music_player_preset_bass_booster
        EqualizerPreset.HIGH_BASS_BOOSTER -> R.string.feature_music_player_preset_high_bass_booster
        EqualizerPreset.BASS_REDUCER -> R.string.feature_music_player_preset_bass_reducer
        EqualizerPreset.TREBLE_BOOSTER -> R.string.feature_music_player_preset_treble_booster
        EqualizerPreset.VOCAL_BOOSTER -> R.string.feature_music_player_preset_vocal_booster
        EqualizerPreset.ACOUSTIC -> R.string.feature_music_player_preset_acoustic
        EqualizerPreset.CLASSICAL -> R.string.feature_music_player_preset_classical
        EqualizerPreset.DANCE -> R.string.feature_music_player_preset_dance
        EqualizerPreset.ELECTRONIC -> R.string.feature_music_player_preset_electronic
        EqualizerPreset.HIP_HOP -> R.string.feature_music_player_preset_hip_hop
        EqualizerPreset.JAZZ -> R.string.feature_music_player_preset_jazz
        EqualizerPreset.LATIN -> R.string.feature_music_player_preset_latin
        EqualizerPreset.LOUNGE -> R.string.feature_music_player_preset_lounge
        EqualizerPreset.PIANO -> R.string.feature_music_player_preset_piano
        EqualizerPreset.POP -> R.string.feature_music_player_preset_pop
        EqualizerPreset.RNB -> R.string.feature_music_player_preset_rnb
        EqualizerPreset.ROCK -> R.string.feature_music_player_preset_rock
        EqualizerPreset.SMALL_SPEAKERS -> R.string.feature_music_player_preset_small_speakers
        EqualizerPreset.SPOKEN_WORD -> R.string.feature_music_player_preset_spoken_word
    }

/** "60 Hz", "910 Hz", "3.6 kHz", "14 kHz". */
internal fun frequencyLabel(hz: Int): String = when {
    hz < 1_000 -> "$hz Hz"
    hz < 10_000 -> String.format(Locale.US, "%.1f kHz", hz / 1000f).replace(".0 kHz", " kHz")
    else -> "${hz / 1000} kHz"
}

private const val CURVE_POINTS = 120
private const val CURVE_RANGE_DB = 15f

/** Half decibels between the two ends. */
private const val BAND_STEPS = 47
