package com.utube.feature.musicplayer

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.util.lerp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.utube.core.player.music.MusicTrack
import com.utube.core.ui.gesture.swipeGestures
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** The space the bar takes above the bottom navigation. */
val MINI_PLAYER_HEIGHT = 58.dp

/**
 * The music player over the whole app, as in YouTube Music: a bar above the bottom navigation that
 * opens under the finger, with one cover growing from the bar into its place on the page.
 *
 * Drag up or tap to open, down to shrink; down on the bar ends playback, up on the open player
 * shows what's next. Nothing is drawn while the queue is empty.
 */
@Composable
fun MusicPlayerSheet(
    sheet: MusicPlayerSheetState,
    /** What's under the bar: the bottom navigation, or the system's. */
    bottomSpace: Dp,
    onArtistClick: (String) -> Unit,
    onAlbumClick: (String) -> Unit,
    /** The playing song's lyrics, filling the space they're given. */
    lyrics: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MusicPlayerViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val track = state.current
    LaunchedEffect(track == null) { if (track == null) sheet.collapse() }
    if (track == null) return

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var panel by rememberSaveable { mutableStateOf<PlayerPanel?>(null) }
    // Composed only while they can be seen, so they can't be touched or read out either.
    val showsBar by remember { derivedStateOf { sheet.fraction < 1f } }
    val showsPage by remember { derivedStateOf { sheet.fraction > 0f } }

    BackToBar(sheet)

    BoxWithConstraints(modifier.fillMaxSize()) {
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val barHeight = with(density) { MINI_PLAYER_HEIGHT.roundToPx() }
        val barTop = height - barHeight - with(density) { bottomSpace.roundToPx() }
        val fling = with(density) { FLING_VELOCITY.toPx() }
        val upNext = with(density) { UP_NEXT_DRAG.toPx() }

        val insets = WindowInsets.systemBars.asPaddingValues()
        val top = insets.calculateTopPadding()
        val place = coverPlace(maxWidth, maxHeight, top, insets.calculateBottomPadding())

        val page = MaterialTheme.colorScheme.background
        val bar = MaterialTheme.colorScheme.surfaceContainerHigh
        val standout by artworkColor(track.artworkUrl)
        val tint by animateColorAsState(standout?.let { it.asBackdrop(page) } ?: page, tween(COLOR_MS), label = "cover color")

        Box(
            Modifier
                .offset { IntOffset(0, lerp(barTop, 0, sheet.fraction) + sheet.over.coerceAtLeast(0f).roundToInt()) }
                .clipToBounds()
                // The page keeps its full size underneath, so opening never lays it out again.
                .layout { measurable, _ ->
                    val content = measurable.measure(Constraints.fixed(width, height))
                    layout(width, lerp(barHeight, height, sheet.fraction)) { content.place(0, 0) }
                }
                .drawBehind {
                    drawRect(lerp(bar, page, (sheet.fraction * 2).coerceAtMost(1f)))
                    drawRect(Brush.verticalGradient(0f to tint, 0.75f to page), alpha = sheet.fraction)
                }
                .draggable(
                    rememberDraggableState { delta -> sheet.drag(delta, barTop.toFloat()) },
                    Orientation.Vertical,
                    onDragStarted = { sheet.stop() },
                    onDragStopped = { velocity ->
                        when {
                            sheet.over > barHeight / 2 -> {
                                viewModel.close()
                                sheet.settle(0f)
                            }
                            sheet.over < -upNext -> {
                                panel = PlayerPanel.UP_NEXT
                                sheet.settle(1f)
                            }
                            else -> sheet.settle(sheet.target(velocity, fling), -velocity / barTop)
                        }
                    },
                ),
        ) {
            // Outside the Scaffold nothing sets a text and icon color: it would be black in the dark theme too.
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                if (showsPage) {
                    NowPlaying(
                        state = state,
                        track = track,
                        place = place,
                        viewModel = viewModel,
                        onClose = { scope.launch { sheet.collapse() } },
                        onArtistClick = { id ->
                            scope.launch { sheet.collapse() }
                            onArtistClick(id)
                        },
                        onAlbumClick = { id ->
                            scope.launch { sheet.collapse() }
                            onAlbumClick(id)
                        },
                        onPanel = { panel = it },
                        modifier = Modifier.graphicsLayer { alpha = ((sheet.fraction - 0.35f) / 0.65f).coerceIn(0f, 1f) },
                    )
                }
                if (showsBar) {
                    Bar(
                        track = track,
                        isPlaying = state.isPlaying,
                        isBuffering = state.isBuffering,
                        hasNext = state.currentIndex < state.queue.lastIndex,
                        viewModel = viewModel,
                        onOpen = { scope.launch { sheet.open() } },
                        modifier = Modifier.graphicsLayer { alpha = (1f - sheet.fraction * 4).coerceIn(0f, 1f) },
                    )
                }
                Cover(
                    track = track,
                    size = place.size,
                    viewModel = viewModel,
                    showPicture = showsPage && track.pictureId != null,
                    pictureAlpha = { ((sheet.fraction - 0.5f) * 2).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .graphicsLayer {
                            val small = COVER_IN_BAR.toPx() / place.size.toPx()
                            val scale = lerp(small, 1f, sheet.fraction)
                            transformOrigin = TransformOrigin(0f, 0f)
                            scaleX = scale
                            scaleY = scale
                            translationX = lerp(COVER_IN_BAR_LEFT.toPx(), place.left.toPx(), sheet.fraction)
                            translationY = lerp(COVER_IN_BAR_TOP.toPx(), place.top.toPx(), sheet.fraction)
                            shape = RoundedCornerShape(lerp(4.dp.toPx() / small, 8.dp.toPx(), sheet.fraction))
                            clip = true
                        }
                        .then(
                            if (sheet.isOpen) {
                                Modifier.swipeGestures(
                                    onSwipeLeft = if (state.currentIndex < state.queue.lastIndex) viewModel::next else null,
                                    onSwipeRight = viewModel::previous,
                                )
                            } else {
                                Modifier.clickable(onClickLabel = null) { scope.launch { sheet.open() } }
                            },
                        ),
                )
            }
        }
    }

    panel?.let { open ->
        PlayerPanels(
            panel = open,
            state = state,
            viewModel = viewModel,
            lyrics = lyrics,
            onSwitch = { panel = it },
            onLeave = {
                panel = null
                scope.launch { sheet.collapse() }
            },
            onDismiss = { panel = null },
        )
    }
}

/** Where the cover sits on the open player. */
internal data class CoverPlace(val left: Dp, val top: Dp, val size: Dp, /** The controls go beside the cover, not under it. */ val isBeside: Boolean)

/** As large as fits with the controls: under them on a tall screen, beside them on a wide one. */
internal fun coverPlace(width: Dp, height: Dp, topInset: Dp, bottomInset: Dp): CoverPlace {
    val usable = height - topInset - bottomInset
    if (width > height) {
        val size = min(usable - 32.dp, width * 0.42f).coerceAtLeast(MIN_COVER)
        return CoverPlace(24.dp, topInset + (usable - size) / 2, size, isBeside = true)
    }
    val size = min(width - 48.dp, usable - PLAYER_HEADER_HEIGHT - CONTROLS_HEIGHT).coerceAtLeast(MIN_COVER)
    return CoverPlace((width - size) / 2, topInset + PLAYER_HEADER_HEIGHT, size, isBeside = false)
}

/** The back gesture shrinks the open player a little as a preview, then all the way. */
@Composable
private fun BackToBar(sheet: MusicPlayerSheetState) {
    // Halfway down the handler is disabled, which cancels it: the sheet has to move on without it.
    val scope = rememberCoroutineScope()
    PredictiveBackHandler(enabled = sheet.isOpen) { events ->
        try {
            events.collect { sheet.fraction = 1f - it.progress * BACK_PREVIEW }
        } catch (e: CancellationException) {
            scope.launch { sheet.open() }
            throw e
        }
        scope.launch { sheet.collapse() }
    }
}

/** The cover, and the music video over it when one is playing. */
@Composable
private fun Cover(
    track: MusicTrack,
    size: Dp,
    viewModel: MusicPlayerViewModel,
    showPicture: Boolean,
    pictureAlpha: () -> Float,
    modifier: Modifier,
) {
    Box(modifier.size(size).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        AsyncImage(track.artworkUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        if (showPicture) MusicPicture(viewModel, Modifier.graphicsLayer { alpha = pictureAlpha() })
    }
}

@Composable
private fun Bar(
    track: MusicTrack,
    isPlaying: Boolean,
    isBuffering: Boolean,
    hasNext: Boolean,
    viewModel: MusicPlayerViewModel,
    onOpen: () -> Unit,
    modifier: Modifier,
) {
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    Column(
        modifier
            .fillMaxWidth()
            .height(MINI_PLAYER_HEIGHT)
            .clickable(onClickLabel = stringResource(R.string.feature_music_player_open), onClick = onOpen),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f).padding(end = 4.dp)) {
            Column(
                Modifier
                    .weight(1f)
                    // Sideways changes the song, as in YouTube Music.
                    .swipeGestures(follow = true, onSwipeLeft = if (hasNext) viewModel::next else null, onSwipeRight = viewModel::previous)
                    .padding(start = COVER_IN_BAR_LEFT + COVER_IN_BAR + 12.dp, end = 12.dp),
            ) {
                Text(track.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    track.artists,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = viewModel::togglePlayPause) {
                when {
                    isBuffering && !isPlaying -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    isPlaying -> Icon(Icons.Filled.Pause, stringResource(R.string.feature_music_player_pause))
                    else -> Icon(Icons.Filled.PlayArrow, stringResource(R.string.feature_music_player_play))
                }
            }
            IconButton(onClick = viewModel::next, enabled = hasNext) {
                Icon(Icons.Filled.SkipNext, stringResource(R.string.feature_music_player_next))
            }
        }
        LinearProgressIndicator(
            progress = { progress.fraction },
            color = MaterialTheme.colorScheme.onSurface,
            trackColor = Color.Transparent,
            drawStopIndicator = {},
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp),
        )
    }
}

/** A cover's color made quiet enough to read text on, whichever way the theme goes. */
private fun Color.asBackdrop(page: Color): Color =
    if (page.luminance() < 0.5f) lerp(this, Color.Black, 0.55f) else lerp(this, Color.White, 0.6f)

internal val PLAYER_HEADER_HEIGHT = 64.dp
private val CONTROLS_HEIGHT = 348.dp
private val MIN_COVER = 96.dp
private val COVER_IN_BAR = 44.dp
private val COVER_IN_BAR_LEFT = 8.dp
private val COVER_IN_BAR_TOP = 6.dp
private val FLING_VELOCITY = 500.dp // per second
private val UP_NEXT_DRAG = 64.dp
private const val BACK_PREVIEW = 0.15f
private const val COLOR_MS = 500
