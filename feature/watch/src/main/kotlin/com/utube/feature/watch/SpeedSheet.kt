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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.SlowMotionVideo
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import com.utube.core.data.model.SpeedRange
import com.utube.core.player.MAX_AUDIO_SPEED
import com.utube.core.player.QualityState
import com.utube.core.player.SleepTimer
import kotlin.math.roundToInt

/** The gear menu: quality and captions (when there's a choice), speed, sleep timer and autoplay. */
/** By its colors: the theme can be set apart from the system's. */
@Composable
internal fun isDarkTheme(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerSettingsSheet(
    quality: QualityState,
    speed: Float,
    captions: CaptionsState,
    sleepTimer: SleepTimer?,
    autoplay: Boolean,
    ambientMode: Boolean,
    onQuality: () -> Unit,
    onSpeed: () -> Unit,
    onCaptions: () -> Unit,
    onSleepTimer: () -> Unit,
    onAutoplay: (Boolean) -> Unit,
    onAmbientMode: (Boolean) -> Unit,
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
            if (captions.tracks.isNotEmpty()) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.feature_watch_captions)) },
                    supportingContent = { Text(captions.selected?.name ?: stringResource(R.string.feature_watch_off)) },
                    leadingContent = { Icon(Icons.Outlined.ClosedCaption, contentDescription = null) },
                    modifier = Modifier.clickable(onClick = onCaptions),
                )
            }
            ListItem(
                headlineContent = { Text(stringResource(R.string.feature_watch_sleep_timer)) },
                supportingContent = { Text(sleepTimerLabel(sleepTimer)) },
                leadingContent = { Icon(Icons.Outlined.Bedtime, contentDescription = null) },
                modifier = Modifier.clickable(onClick = onSleepTimer),
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.feature_watch_autoplay)) },
                leadingContent = { Icon(Icons.Outlined.SlowMotionVideo, contentDescription = null) },
                trailingContent = { Switch(checked = autoplay, onCheckedChange = null) },
                modifier = Modifier.toggleable(value = autoplay, role = Role.Switch, onValueChange = onAutoplay),
            )
            // Only the dark theme has the glow, as on YouTube.
            if (isDarkTheme()) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.feature_watch_ambient)) },
                    leadingContent = { Icon(Icons.Outlined.LightMode, contentDescription = null) },
                    trailingContent = { Switch(checked = ambientMode, onCheckedChange = null) },
                    modifier = Modifier.toggleable(value = ambientMode, role = Role.Switch, onValueChange = onAmbientMode),
                )
            }
        }
    }
}

/**
 * Speed picker, as in YouTube Vanced: the speeds from Settings ([range]) as one-tap chips, and a
 * slider and ± buttons stepping through them. Changes apply as you go, so you hear the result
 * before closing the sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SpeedSheet(
    speed: Float,
    range: SpeedRange,
    onSpeed: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    val values = range.values
    // The slider moves smoothly; the player only gets the speeds offered.
    var dragging by remember { mutableStateOf<Float?>(null) }
    val shown = range.snap(dragging ?: speed)
    val index = values.indexOf(range.snap(speed))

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
                speedLabel(shown),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 8.dp),
            )
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp)) {
                IconButton(onClick = { values.getOrNull(index - 1)?.let(onSpeed) }, enabled = index > 0) {
                    Icon(Icons.Outlined.Remove, stringResource(R.string.feature_watch_speed_slower))
                }
                Slider(
                    value = (dragging ?: speed).coerceIn(range.min, range.max),
                    onValueChange = { dragging = it },
                    onValueChangeFinished = {
                        dragging?.let { onSpeed(range.snap(it)) }
                        dragging = null
                    },
                    valueRange = range.min..range.max,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { values.getOrNull(index + 1)?.let(onSpeed) }, enabled = index in 0 until values.lastIndex) {
                    Icon(Icons.Outlined.Add, stringResource(R.string.feature_watch_speed_faster))
                }
            }
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
            ) {
                items(values) { value ->
                    FilterChip(
                        selected = value == range.snap(speed),
                        onClick = { onSpeed(value) },
                        label = { Text(if (value == 1f) stringResource(R.string.feature_watch_speed_normal) else speedLabel(value)) },
                    )
                }
            }
            if (range.max > MAX_AUDIO_SPEED) {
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
