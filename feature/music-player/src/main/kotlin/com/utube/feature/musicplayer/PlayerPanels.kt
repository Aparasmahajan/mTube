package com.utube.feature.musicplayer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import com.utube.core.player.music.MusicPlayerState
import com.utube.core.player.music.MusicSleepTimer
import com.utube.core.player.music.MusicTrack
import com.utube.core.ui.component.CategoryChip
import com.utube.core.ui.component.quietSliderColors
import com.utube.core.ui.component.SwipeAction
import com.utube.core.ui.component.SwipeDirection
import com.utube.core.ui.format.formatDuration
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerPanels(
    panel: PlayerPanel,
    state: MusicPlayerState,
    viewModel: MusicPlayerViewModel,
    lyrics: @Composable () -> Unit,
    onSwitch: (PlayerPanel) -> Unit,
    /** Shrinks the player too, for a page opened from a panel. */
    onLeave: () -> Unit,
    onDismiss: () -> Unit,
) {
    when (panel) {
        PlayerPanel.EQUALIZER -> EqualizerSheet(onDismiss)
        PlayerPanel.SPEED -> SpeedSheet(state.speed, viewModel::setSpeed, onDismiss)
        PlayerPanel.SLEEP_TIMER -> SleepTimerSheet(state.sleepTimer, viewModel, onDismiss)
        PlayerPanel.UP_NEXT, PlayerPanel.LYRICS, PlayerPanel.RELATED -> ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(Modifier.fillMaxHeight(0.9f)) {
                TabRow(selectedTabIndex = panel.ordinal, containerColor = Color.Transparent) {
                    listOf(
                        PlayerPanel.UP_NEXT to R.string.feature_music_player_up_next,
                        PlayerPanel.LYRICS to R.string.feature_music_player_lyrics,
                        PlayerPanel.RELATED to R.string.feature_music_player_related,
                    ).forEach { (tab, label) ->
                        Tab(selected = tab == panel, onClick = { onSwitch(tab) }, text = { Text(stringResource(label)) })
                    }
                }
                when (panel) {
                    PlayerPanel.UP_NEXT -> UpNext(state, viewModel)
                    PlayerPanel.LYRICS -> Box(Modifier.weight(1f)) { lyrics() }
                    else -> Box(Modifier.weight(1f)) { Related(onLeave) }
                }
            }
        }
    }
}

/** A queue entry with a key that tells a song's second appearance from its first. */
internal data class QueueRow(val key: String, val track: MusicTrack)

internal fun List<MusicTrack>.toRows(): List<QueueRow> {
    val seen = HashMap<String, Int>()
    return map { track ->
        val count = seen.merge(track.videoId, 1, Int::plus)
        QueueRow("${track.videoId}#$count", track)
    }
}

/** What plays next, with ways to steer a radio. Drag a song by its handle to move it; swipe it to the left to remove it. */
@Composable
private fun UpNext(state: MusicPlayerState, viewModel: MusicPlayerViewModel) {
    var saving by rememberSaveable { mutableStateOf(false) }
    if (saving) NewPlaylistDialog(R.string.feature_music_player_queue_save, viewModel::saveQueue, onDismiss = { saving = false })
    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        TextButton(onClick = { saving = true }) { Text(stringResource(R.string.feature_music_player_queue_save)) }
        TextButton(onClick = viewModel::clearUpNext, enabled = state.currentIndex < state.queue.lastIndex) {
            Text(stringResource(R.string.feature_music_player_queue_clear))
        }
    }
    if (state.filters.isNotEmpty()) {
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            items(state.filters, key = { it.playlistId }) { filter ->
                CategoryChip(filter.title, filter.isSelected, onClick = { viewModel.tuneRadio(filter) }, modifier = Modifier.padding(end = 8.dp))
            }
        }
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = state.currentIndex.coerceAtLeast(0))
    val ids = state.queue.map { it.videoId }
    // The order on screen while dragging; the player hears about it when the finger lifts.
    val rows = remember(ids) { state.queue.toRows().toMutableStateList() }
    val currentKey = remember(ids, state.currentIndex) { state.queue.toRows().getOrNull(state.currentIndex)?.key }
    val drag = remember(ids) { RowDrag(listState, rows, viewModel::move) }

    LazyColumn(state = listState, modifier = Modifier.fillMaxWidth()) {
        itemsIndexed(rows, key = { _, row -> row.key }) { index, row ->
            val isCurrent = row.key == currentKey
            val isDragged = row.key == drag.key
            SwipeAction(
                SwipeDirection.LEFT,
                Icons.Outlined.Delete,
                stringResource(R.string.feature_music_player_remove),
                color = MaterialTheme.colorScheme.error,
                onSwiped = {
                    // The queue may have moved on since this row was drawn.
                    rows.indexOfFirst { it.key == row.key }.takeIf { it >= 0 }?.let(viewModel::removeAt)
                },
                modifier = if (isDragged) Modifier.zIndex(1f).graphicsLayer { translationY = drag.offset } else Modifier.animateItem(),
                enabled = !isCurrent && drag.key == null,
                removes = true,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (isCurrent || isDragged) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                        .clickable { viewModel.skipTo(index) }
                        .padding(vertical = 8.dp),
                ) {
                    Icon(
                        Icons.Outlined.DragHandle,
                        stringResource(R.string.feature_music_player_move),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .pointerInput(row.key, drag) {
                                detectDragGestures(
                                    onDragStart = { drag.start(row.key) },
                                    onDragEnd = drag::end,
                                    onDragCancel = drag::end,
                                    onDrag = { change, amount ->
                                        change.consume()
                                        drag.by(amount.y)
                                    },
                                )
                            }
                            .padding(12.dp),
                    )
                    AsyncImage(
                        row.track.artworkUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    )
                    Column(
                        Modifier
                            .weight(1f)
                            .padding(horizontal = 16.dp),
                    ) {
                        Text(
                            row.track.title,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (isCurrent) FontWeight.Bold else null,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            listOfNotNull(row.track.artists, row.track.durationSeconds?.let { formatDuration(it.toLong()) }).joinToString(" • "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!isCurrent) {
                        IconButton(onClick = { viewModel.removeAt(index) }) {
                            Icon(Icons.Outlined.Close, stringResource(R.string.feature_music_player_remove))
                        }
                    }
                }
            }
        }
        if (state.isLoadingQueue) {
            item(key = "loading") {
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp)) }
            }
        }
    }
}

/** A row being dragged through [rows]: it follows the finger, and the rows it passes make room. */
private class RowDrag(private val list: LazyListState, private val rows: MutableList<QueueRow>, private val onMoved: (Int, Int) -> Unit) {
    var key by mutableStateOf<String?>(null)
        private set
    var offset by mutableFloatStateOf(0f)
        private set
    private var startIndex = -1

    fun start(row: String) {
        key = row
        offset = 0f
        startIndex = rows.indexOfFirst { it.key == row }
    }

    fun by(amount: Float) {
        offset += amount
        val visible = list.layoutInfo.visibleItemsInfo
        val dragged = visible.firstOrNull { it.key == key } ?: return
        val middle = dragged.offset + offset + dragged.size / 2f
        val target = visible.firstOrNull { it.key != key && it.index < rows.size && middle >= it.offset && middle < it.offset + it.size } ?: return
        val from = rows.indexOfFirst { it.key == key }
        // Not laid out yet since the last swap.
        if (from != dragged.index) return
        // The list holds on to its first row, and would scroll along when that one moves.
        if (list.firstVisibleItemIndex == from || list.firstVisibleItemIndex == target.index) {
            list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        }
        rows.add(target.index, rows.removeAt(from))
        offset -= if (target.index > from) target.offset + target.size - (dragged.offset + dragged.size) else target.offset - dragged.offset
    }

    fun end() {
        val to = rows.indexOfFirst { it.key == key }
        val from = startIndex
        key = null
        offset = 0f
        if (from >= 0 && to >= 0 && from != to) onMoved(from, to)
    }
}

/** How fast songs play; the pitch stays. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpeedSheet(speed: Float, onSpeed: (Float) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier
                .navigationBarsPadding()
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        ) {
            val title = stringResource(R.string.feature_music_player_speed)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                Text(speedLabel(speed), style = MaterialTheme.typography.titleMedium)
            }
            Slider(
                value = speed,
                onValueChange = { onSpeed((it * 20).roundToInt() / 20f) },
                valueRange = MIN_SPEED..MAX_SPEED,
                colors = quietSliderColors(),
                modifier = Modifier.semantics { contentDescription = title },
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(SPEEDS) { CategoryChip(speedLabel(it), selected = it == speed, onClick = { onSpeed(it) }) }
            }
        }
    }
}

/** "1.25×". */
@Composable
internal fun speedLabel(speed: Float): String =
    stringResource(R.string.feature_music_player_speed_value, String.format(Locale.getDefault(), "%.2f", speed).trimEnd('0').trimEnd('.', ','))

/** The sleep timer: pick a time or the end of the song; once set, add to it or turn it off. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SleepTimerSheet(timer: MusicSleepTimer?, viewModel: MusicPlayerViewModel, onDismiss: () -> Unit) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    if (choosing) {
        CustomSleepDialog(
            onSet = { minutes ->
                viewModel.sleepAfter(minutes)
                onDismiss()
            },
            onDismiss = { choosing = false },
        )
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding(),
        ) {
            Text(
                stringResource(R.string.feature_music_player_sleep),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            @Composable
            fun option(label: String, selected: Boolean = false, action: () -> Unit) = ListItem(
                headlineContent = { Text(label) },
                trailingContent = if (selected) ({ RadioButton(selected = true, onClick = null) }) else null,
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable {
                    action()
                    onDismiss()
                },
            )
            if (timer != null) {
                if (timer is MusicSleepTimer.At) {
                    Text(
                        stringResource(R.string.feature_music_player_sleep_left, sleepLabel(timer, viewModel)),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    option(stringResource(R.string.feature_music_player_sleep_extend)) { viewModel.extendSleep() }
                }
                option(stringResource(R.string.feature_music_player_sleep_off)) { viewModel.cancelSleep() }
            }
            SLEEP_MINUTES.forEach { minutes ->
                option(pluralStringResource(R.plurals.feature_music_player_minutes, minutes, minutes)) { viewModel.sleepAfter(minutes) }
            }
            ListItem(
                headlineContent = { Text(stringResource(R.string.feature_music_player_sleep_custom)) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable { choosing = true },
            )
            option(stringResource(R.string.feature_music_player_sleep_end_of_song), timer == MusicSleepTimer.EndOfSong) { viewModel.sleepAtEndOfSong() }
        }
    }
}

/** Any number of minutes, up to a night's worth. */
@Composable
private fun CustomSleepDialog(onSet: (Int) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val minutes = sleepMinutes(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.feature_music_player_sleep)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { input -> text = input.filter(Char::isDigit).take(3) },
                label = { Text(stringResource(R.string.feature_music_player_sleep_minutes)) },
                supportingText = { Text(stringResource(R.string.feature_music_player_sleep_limit, MAX_SLEEP_MINUTES)) },
                isError = text.isNotEmpty() && minutes == null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        },
        confirmButton = {
            TextButton(enabled = minutes != null, onClick = { minutes?.let(onSet) }) { Text(stringResource(R.string.feature_music_player_sleep_set)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}

/** What was typed as a sleep time, or null when it isn't one. */
internal fun sleepMinutes(text: String): Int? = text.toIntOrNull()?.takeIf { it in 1..MAX_SLEEP_MINUTES }

private val SLEEP_MINUTES = listOf(5, 10, 15, 30, 45, 60)
private const val MAX_SLEEP_MINUTES = 720
private const val MIN_SPEED = 0.5f
private const val MAX_SPEED = 2f
private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
