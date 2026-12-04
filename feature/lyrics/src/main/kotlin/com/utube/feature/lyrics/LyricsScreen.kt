package com.utube.feature.lyrics

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.MusicOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utube.core.data.model.LyricLine
import com.utube.core.data.model.Lyrics
import com.utube.core.data.model.indexAt
import com.utube.core.ui.component.ErrorState
import com.utube.core.ui.component.LoadingState
import com.utube.core.ui.component.MessageState

@Composable
internal fun LyricsScreen(
    modifier: Modifier = Modifier,
    viewModel: LyricsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val track = state.track
    if (track == null) {
        MessageState(stringResource(R.string.feature_lyrics_nothing_playing), modifier, icon = Icons.Outlined.MusicNote)
        return
    }

    Column(modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
            Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                track.artists,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        when (val content = state.content) {
            LyricsContent.Loading -> LoadingState()
            LyricsContent.NotFound -> MessageState(stringResource(R.string.feature_lyrics_not_found), icon = Icons.Outlined.MusicOff)
            is LyricsContent.Error -> ErrorState(content.error, onRetry = viewModel::retry)
            is LyricsContent.Loaded -> when (val lyrics = content.lyrics) {
                is Lyrics.Synced -> {
                    val position by viewModel.positionMs.collectAsStateWithLifecycle()
                    // Keyed by song so a new song starts at the top.
                    key(track.videoId) {
                        SyncedLyrics(lyrics.lines, lyrics.source, position, onLineClick = viewModel::seekTo)
                    }
                }
                is Lyrics.Plain -> PlainLyrics(lyrics.text, lyrics.source)
                is Lyrics.Instrumental -> MessageState(stringResource(R.string.feature_lyrics_instrumental), icon = Icons.Outlined.MusicNote)
            }
        }
    }
}

/**
 * Lines scroll to keep the one playing a third of the way down. Scrolling by hand pauses that for
 * a few seconds; tapping a line seeks to it.
 */
@Composable
private fun SyncedLyrics(lines: List<LyricLine>, source: String?, positionMs: Long, onLineClick: (Long) -> Unit) {
    val listState = rememberLazyListState()
    // Shown a moment early so the eye arrives as the line is sung.
    val current = lines.indexAt(positionMs + LEAD_MS)
    var userScrolledAt by remember { mutableLongStateOf(0L) }

    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect {
            if (it is DragInteraction.Start || it is DragInteraction.Stop) userScrolledAt = System.currentTimeMillis()
        }
    }
    LaunchedEffect(current) {
        if (current >= 0 && System.currentTimeMillis() - userScrolledAt > MANUAL_SCROLL_HOLD_MS) {
            listState.animateScrollToItem(current)
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = maxHeight / 3, bottom = maxHeight / 2),
            modifier = Modifier.fillMaxSize(),
        ) {
            itemsIndexed(lines) { index, line ->
                val color by animateColorAsState(
                    when {
                        index == current -> MaterialTheme.colorScheme.onSurface
                        index < current -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    },
                    label = "lyricColor",
                )
                Text(
                    text = line.text.ifEmpty { "♪" },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = color,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onLineClick(line.startMs) }
                        .padding(horizontal = 24.dp, vertical = 10.dp),
                )
            }
            if (source != null) item { SourceLine(source) }
        }
    }
}

@Composable
private fun PlainLyrics(text: String, source: String?) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
    ) {
        Text(text, style = MaterialTheme.typography.titleLarge, lineHeight = MaterialTheme.typography.headlineSmall.lineHeight)
        if (source != null) SourceLine(source, Modifier.padding(top = 24.dp))
        Text(
            stringResource(R.string.feature_lyrics_not_synced),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 24.dp),
        )
    }
}

@Composable
private fun SourceLine(source: String, modifier: Modifier = Modifier) {
    Text(
        stringResource(R.string.feature_lyrics_source, source),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(horizontal = 24.dp, vertical = 16.dp),
    )
}

private const val LEAD_MS = 300L
private const val MANUAL_SCROLL_HOLD_MS = 4_000L
