package com.utube.feature.watch

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import com.utube.core.player.MAX_AUDIO_SPEED
import com.utube.core.player.MIN_SPEED
import com.utube.core.player.QualityState
import kotlin.math.roundToInt

/** The gear menu: quality (when there's a choice) and playback speed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerSettingsSheet(
    quality: QualityState,
    speed: Float,
    onQuality: () -> Unit,
    onSpeed: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.navigationBarsPadding()) {
            if (quality.available.isNotEmpty()) {
                val current = quality.selected?.label
                    ?: quality.playing?.let { stringResource(R.string.feature_watch_quality_auto_playing, it.label) }
                    ?: stringResource(R.string.feature_watch_quality_auto)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.feature_watch_quality)) },
                    supportingContent = { Text(current) },
                    leadingContent = { Icon(Icons.Outlined.HighQuality, contentDescription = null) },
                    modifier = Modifier.clickable(onClick = onQuality),
                )
            }
            ListItem(
                headlineContent = { Text(stringResource(R.string.feature_watch_speed)) },
                supportingContent = { Text(speedLabel(speed)) },
                leadingContent = { Icon(Icons.Outlined.Speed, contentDescription = null) },
                modifier = Modifier.clickable(onClick = onSpeed),
            )
        }
    }
}

/**
 * Speed picker: presets for one tap, a slider and ± buttons for anything in between, in steps
 * of [SPEED_STEP]. Changes apply as you go, so you hear the result before closing the sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SpeedSheet(
    speed: Float,
    maxSpeed: Float,
    onSpeed: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    // The slider moves smoothly; the player only gets whole steps.
    var dragging by remember { mutableStateOf<Float?>(null) }
    val shown = dragging ?: speed
    val presets = SPEED_PRESETS.filter { it <= maxSpeed }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            Text(stringResource(R.string.feature_watch_speed), style = MaterialTheme.typography.titleMedium)
            Text(
                speedLabel(snap(shown, maxSpeed)),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 8.dp),
            )
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp)) {
                IconButton(onClick = { onSpeed(snap(speed - SPEED_STEP, maxSpeed)) }, enabled = speed > MIN_SPEED) {
                    Icon(Icons.Outlined.Remove, stringResource(R.string.feature_watch_speed_slower))
                }
                Slider(
                    value = shown.coerceIn(MIN_SPEED, maxSpeed),
                    onValueChange = { dragging = it },
                    onValueChangeFinished = {
                        dragging?.let { onSpeed(snap(it, maxSpeed)) }
                        dragging = null
                    },
                    valueRange = MIN_SPEED..maxSpeed,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { onSpeed(snap(speed + SPEED_STEP, maxSpeed)) }, enabled = speed < maxSpeed) {
                    Icon(Icons.Outlined.Add, stringResource(R.string.feature_watch_speed_faster))
                }
            }
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
            ) {
                items(presets) { preset ->
                    FilterChip(
                        selected = preset == speed,
                        onClick = { onSpeed(preset) },
                        label = { Text(if (preset == 1f) stringResource(R.string.feature_watch_speed_normal) else speedLabel(preset)) },
                    )
                }
            }
            if (maxSpeed > MAX_AUDIO_SPEED) {
                Text(
                    stringResource(R.string.feature_watch_speed_muted, speedLabel(MAX_AUDIO_SPEED)),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (speed > MAX_AUDIO_SPEED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                )
            }
        }
    }
}

/** "1×", "1.25×", "0.5×". */
internal fun speedLabel(speed: Float): String {
    val hundredths = (speed * 100).roundToInt()
    val text = when {
        hundredths % 100 == 0 -> (hundredths / 100).toString()
        hundredths % 10 == 0 -> "%d.%d".format(hundredths / 100, hundredths % 100 / 10)
        else -> "%d.%02d".format(hundredths / 100, hundredths % 100)
    }
    return "$text×"
}

/** Rounds to the nearest [SPEED_STEP] inside the allowed range. */
internal fun snap(speed: Float, maxSpeed: Float): Float =
    ((speed / SPEED_STEP).roundToInt() * SPEED_STEP).coerceIn(MIN_SPEED, maxSpeed)

internal const val SPEED_STEP = 0.05f

internal val SPEED_PRESETS = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f, 4f, 5f, 6f, 8f, 10f)
