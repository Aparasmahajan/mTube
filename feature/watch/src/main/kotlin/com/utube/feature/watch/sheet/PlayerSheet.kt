package com.utube.feature.watch.sheet

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.core.os.bundleOf
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.DEFAULT_ARGS_KEY
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.SAVED_STATE_REGISTRY_OWNER_KEY
import androidx.lifecycle.VIEW_MODEL_STORE_OWNER_KEY
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.MutableCreationExtras
import com.utube.core.ui.pip.PipHost
import com.utube.core.ui.pip.findActivity
import com.utube.core.ui.pip.pipAspectRatio
import com.utube.core.ui.pip.rememberIsInPipMode
import com.utube.core.ui.theme.BrandRed
import com.utube.feature.watch.R
import com.utube.feature.watch.VIDEO_ID_ARG
import com.utube.feature.watch.WatchControls
import com.utube.feature.watch.WatchPage
import com.utube.feature.watch.WatchPanels
import com.utube.feature.watch.WatchUiState
import com.utube.feature.watch.WatchViewModel
import com.utube.feature.watch.isDarkTheme
import com.utube.feature.watch.player.AmbientColors
import com.utube.feature.watch.player.FollowColors
import com.utube.feature.watch.player.PlayerSurface
import com.utube.feature.watch.player.PlayerUiState
import com.utube.feature.watch.player.rememberPlayerUiState
import com.utube.feature.watch.rememberFullscreenState
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * The player over the app: the watch page while open, a floating video while minimized, and the
 * whole window in picture-in-picture, all with the same video surface. Put it on top of the app's
 * content, filling the window.
 *
 * @param hidden true where another player has the screen (Shorts); the video waits, paused.
 * @param bottomBar height of what's at the bottom of the app; the floating video stays above it.
 */
@Composable
fun PlayerSheet(
    controller: PlayerSheetViewModel,
    hidden: Boolean,
    bottomBar: Dp,
    onChannelClick: (String) -> Unit,
    onShortClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by controller.state.collectAsStateWithLifecycle()
    val motion = remember { PlayerMotion() }
    val sheet = state.sheet
    if (sheet == null) {
        LaunchedEffect(Unit) { motion.reset() }
        return
    }
    if (hidden) {
        LaunchedEffect(Unit) { controller.player.pause() }
        return
    }

    val activity = LocalContext.current.findActivity() as ComponentActivity
    val owner = remember(sheet, activity) { SheetOwner(sheet, activity) }
    val viewModel = hiltViewModel<WatchViewModel>(owner)
    val player = controller.player
    val playerState = rememberPlayerUiState(player)
    val inPip = rememberIsInPipMode()
    val expanded = state.expanded
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) { motion.enter(expanded) }
    LaunchedEffect(expanded) { motion.settle(expanded) }

    LifecycleStartEffect(viewModel) {
        viewModel.onScreenStarted()
        // Rotation keeps the activity (configChanges), but multi-window or other config changes may not.
        onStopOrDispose { if (!activity.isChangingConfigurations) viewModel.onScreenStopped() }
    }
    LifecycleStartEffect(controller, inPip) {
        controller.onWatched(!inPip)
        onStopOrDispose { controller.onWatched(false) }
    }

    // While its video plays, leaving the app shrinks the player into a PiP window.
    val pipHost = activity as? PipHost
    DisposableEffect(pipHost, playerState.wantsToPlay, playerState.videoWidth, playerState.videoHeight) {
        pipHost?.setPipEligible(controller, playerState.wantsToPlay, pipAspectRatio(playerState.videoWidth, playerState.videoHeight))
        onDispose { pipHost?.setPipEligible(controller, false, null) }
    }

    val fullscreen = rememberFullscreenState(activity, enabled = expanded)
    val isFullscreen = fullscreen.isFullscreen && expanded
    val minimize: () -> Unit = {
        // A page that failed to load has nothing to float.
        if (viewModel.uiState.value is WatchUiState.Error && !viewModel.ownsPlayer) controller.close() else controller.minimize()
    }
    val panels = remember(sheet) { WatchPanels() }
    val ambientMode by viewModel.ambientMode.collectAsStateWithLifecycle()
    val colors = remember { AmbientColors() }
    val glows = ambientMode && isDarkTheme() && expanded && !inPip
    if (glows) FollowColors(colors, playerState.isPlaying)
    var zoomToFill by remember { mutableStateOf(false) }

    MinimizeOnBack(enabled = expanded && !isFullscreen && !inPip, motion, onMinimize = minimize)

    BoxWithConstraints(modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val fills = isFullscreen || inPip
        val top = if (fills) 0.dp else with(density) { WindowInsets.statusBars.getTop(this).toDp() }
        // 16:9, but on wide windows no taller than leaves room for the page.
        val videoHeight = if (fills) maxHeight else min(maxWidth * 9 / 16, maxHeight * MAX_VIDEO_HEIGHT)
        val miniWidth = min(maxWidth * MINI_WIDTH, MINI_MAX_WIDTH)
        val geometry = with(density) {
            PlayerGeometry(
                width = maxWidth.toPx(),
                height = maxHeight.toPx(),
                top = top.toPx(),
                videoHeight = videoHeight.toPx(),
                miniWidth = miniWidth.toPx(),
                margin = MINI_MARGIN.toPx(),
                miniTop = (top + APP_BAR).toPx(),
                miniBottom = (maxHeight - bottomBar).toPx(),
            )
        }
        val currentGeometry by rememberUpdatedState(geometry)
        fun placement(): PlayerGeometry.Placement {
            if (fills) return PlayerGeometry.Placement(0f, 0f, 1f)
            val at = geometry.at(motion.progress.value, motion.corner, motion.miniDrag.value)
            return at.copy(y = at.y + (1 - motion.appear.value) * (geometry.height - at.y))
        }

        // The page slides down behind the shrinking video and fades out.
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (fills) return@graphicsLayer
                    // Out of the way of touches while the video floats.
                    translationY = if (motion.isFloating) geometry.height * 2 else placement().y - geometry.top
                    alpha = ((motion.progress.value - 0.15f) / 0.6f).coerceIn(0f, 1f)
                }
                .then(if (expanded) Modifier else Modifier.clearAndSetSemantics {}),
        ) {
            if (!fills) {
                if (glows) {
                    val background = MaterialTheme.colorScheme.background
                    val glowHeight = top + videoHeight * (1 + GLOW_REACH)
                    colors.Glow(
                        scrim = Brush.verticalGradient(
                            0f to background.copy(alpha = 0.6f),
                            (top + videoHeight) / glowHeight to background.copy(alpha = 0.68f),
                            1f to background,
                        ),
                        modifier = Modifier.fillMaxWidth().height(glowHeight),
                    )
                }
                key(sheet) {
                    WatchPage(
                        viewModel = viewModel,
                        panels = panels,
                        onVideoClick = { id ->
                            viewModel.moveTo(id)
                            controller.open(id)
                        },
                        // As on YouTube, the player minimizes and the channel opens under it.
                        onChannelClick = {
                            controller.minimize()
                            onChannelClick(it)
                        },
                        onShortClick = onShortClick,
                        modifier = Modifier.padding(top = top + videoHeight),
                    )
                }
            }
        }

        Box(
            Modifier
                .size(maxWidth, videoHeight)
                .graphicsLayer {
                    val at = placement()
                    transformOrigin = TransformOrigin(0f, 0f)
                    translationX = at.x
                    translationY = at.y
                    scaleX = at.scale
                    scaleY = at.scale
                    if (!fills) {
                        val floating = 1 - motion.progress.value
                        shape = RoundedCornerShape((MINI_CORNER.toPx() / at.scale) * floating)
                        clip = floating > 0f
                        shadowElevation = MINI_ELEVATION.toPx() * floating
                    }
                }
                .background(Color.Black)
                .openPlayerDrag(
                    motion = motion,
                    scope = scope,
                    enabled = expanded && !inPip && panels.preciseSeekFrom == null,
                    isFullscreen = isFullscreen,
                    geometry = { currentGeometry },
                    onFullscreen = { if (it) fullscreen.enter() else fullscreen.exit() },
                    onSuggestions = { panels.showSuggestions = it },
                    suggestionsShown = { panels.showSuggestions },
                    onSettled = { if (it) controller.expand() else minimize() },
                ),
        ) {
            // Beside a video that doesn't fill its box, such as 16:9 on a longer screen.
            if (glows) colors.Glow(SolidColor(Color.Black.copy(alpha = 0.6f)), Modifier.fillMaxSize())
            PlayerSurface(player, playerState, zoomToFill = zoomToFill && isFullscreen, onTexture = { colors.texture = it })
            key(sheet) {
                WatchControls(
                    viewModel = viewModel,
                    controller = controller,
                    panels = panels,
                    state = playerState,
                    visible = !inPip && (motion.isOpen || isFullscreen),
                    fullscreen = fullscreen,
                    isFullscreen = isFullscreen,
                    zoomToFill = zoomToFill,
                    onZoomToFill = { zoomToFill = it },
                    onBack = minimize,
                )
            }
        }

        if (motion.isLanding && !fills) {
            val nowPlaying by controller.nowPlaying.collectAsStateWithLifecycle()
            val close: () -> Unit = {
                scope.launch {
                    motion.leave()
                    controller.close()
                }
            }
            FloatingControls(
                state = playerState,
                title = nowPlaying?.title.orEmpty(),
                onPlayPause = { if (player.isPlaying) player.pause() else player.play() },
                onClose = close,
                onOpen = controller::expand,
                modifier = Modifier
                    .offset { placement().let { IntOffset(it.x.roundToInt(), it.y.roundToInt()) } }
                    .size(miniWidth, videoHeight * (miniWidth / maxWidth))
                    .graphicsLayer { alpha = (1 - motion.progress.value * 5).coerceIn(0f, 1f) }
                    .floatingPlayerDrag(motion, scope, geometry = { currentGeometry }, onDismiss = close),
            )
        }
    }
}

/** Back shrinks the player along with the finger (Android 14+ back gesture), then minimizes it. */
@Composable
private fun MinimizeOnBack(enabled: Boolean, motion: PlayerMotion, onMinimize: () -> Unit) {
    // The newest handler gets back first. After a restart that must still be this one and not the
    // navigation under it, which composes later in the first frame.
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        withFrameNanos {}
        ready = true
    }
    if (!enabled || !ready) return
    val scope = rememberCoroutineScope()
    PredictiveBackHandler { events ->
        try {
            events.collect { motion.progress.snapTo(1 - it.progress * BACK_PREVIEW) }
            onMinimize()
        } catch (e: CancellationException) {
            scope.launch { motion.settle(expanded = true) }
            throw e
        }
    }
}

/** Buttons over the floating video, as on YouTube: tap to open, close, and play or pause. */
@Composable
private fun FloatingControls(
    state: PlayerUiState,
    title: String,
    onPlayPause: () -> Unit,
    onClose: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(MINI_CORNER))
            .clickable(onClickLabel = stringResource(R.string.feature_watch_open_player, title), onClick = onOpen),
    ) {
        IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopEnd).size(40.dp)) {
            Icon(
                Icons.Filled.Close,
                stringResource(R.string.feature_watch_close_player),
                tint = Color.White,
                modifier = Modifier.background(Color.Black.copy(alpha = 0.45f), CircleShape).padding(4.dp).size(18.dp),
            )
        }
        IconButton(onClick = onPlayPause, modifier = Modifier.align(Alignment.Center).size(48.dp)) {
            Icon(
                if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                stringResource(if (state.isPlaying) R.string.feature_watch_pause else R.string.feature_watch_play),
                tint = Color.White,
                modifier = Modifier.background(Color.Black.copy(alpha = 0.45f), CircleShape).padding(6.dp).size(26.dp),
            )
        }
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(3.dp)
                .drawBehind {
                    val fraction = if (state.durationMs > 0) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
                    drawRect(Color.White.copy(alpha = 0.3f))
                    drawRect(BrandRed, size = size.copy(width = size.width * fraction))
                },
        )
    }
}

/** Gives each video in the player its own [WatchViewModel], outside of any navigation entry. */
private class SheetOwner(sheet: PlayerSheetViewModel.Sheet, activity: ComponentActivity) :
    ViewModelStoreOwner, HasDefaultViewModelProviderFactory {

    override val viewModelStore: ViewModelStore = sheet.store
    override val defaultViewModelProviderFactory: ViewModelProvider.Factory = ViewModelProvider.NewInstanceFactory()
    override val defaultViewModelCreationExtras: CreationExtras = MutableCreationExtras().apply {
        set(ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY, activity.applicationContext as Application)
        set(SAVED_STATE_REGISTRY_OWNER_KEY, activity)
        set(VIEW_MODEL_STORE_OWNER_KEY, this@SheetOwner)
        set(DEFAULT_ARGS_KEY, bundleOf(VIDEO_ID_ARG to sheet.videoId))
    }
}

private const val MAX_VIDEO_HEIGHT = 0.6f
private const val MINI_WIDTH = 0.52f

/** How far under the video its glow reaches, in video heights. */
private const val GLOW_REACH = 0.7f
private val MINI_MAX_WIDTH = 260.dp
private val MINI_MARGIN = 12.dp
private val MINI_CORNER = 12.dp
private val MINI_ELEVATION = 8.dp
private val APP_BAR = 64.dp

/** How far a back gesture, at its end, has shrunk the player before it's let go. */
private const val BACK_PREVIEW = 0.35f
