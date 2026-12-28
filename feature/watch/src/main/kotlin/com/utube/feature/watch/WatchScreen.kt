package com.utube.feature.watch

import android.Manifest
import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.utube.core.download.DownloadOption
import com.utube.core.download.DownloadState
import com.utube.core.extractor.YouTubeIds
import com.utube.core.extractor.model.VideoDetails
import com.utube.core.ui.component.CommentsSheet
import com.utube.core.ui.component.VideoErrorState
import com.utube.core.ui.component.LoadingState
import com.utube.core.ui.component.LocalVideoActions
import com.utube.core.ui.component.VideoCard
import com.utube.core.ui.component.shareVideo
import com.utube.feature.watch.WatchPanels.Panel
import com.utube.feature.watch.player.FilmStrip
import com.utube.feature.watch.player.PlayerOverlay
import com.utube.feature.watch.player.PlayerUiState
import com.utube.feature.watch.player.Suggestions
import com.utube.feature.watch.sheet.PlayerSheetViewModel

/** What's open over a watch page: a sheet or dialog. */
@Stable
internal class WatchPanels {
    enum class Panel { NONE, SETTINGS, QUALITY, SPEED, CAPTIONS, SLEEP_TIMER, DESCRIPTION, COMMENTS, DOWNLOAD, DELETE_DOWNLOAD }

    var open by mutableStateOf(Panel.NONE)
    /** The row of related videos over a full-screen video. */
    var showSuggestions by mutableStateOf(false)
    /** Where the film strip for precise seeking opened; null while it's closed. */
    var preciseSeekFrom by mutableStateOf<Long?>(null)
    var downloadOptions by mutableStateOf<List<DownloadOption>>(emptyList())

    fun close() {
        open = Panel.NONE
    }
}

/** Everything under the video: title, channel, actions, comments and related videos. */
@Composable
internal fun WatchPage(
    viewModel: WatchViewModel,
    panels: WatchPanels,
    onVideoClick: (String) -> Unit,
    onChannelClick: (String) -> Unit,
    onShortClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val dislikes by viewModel.dislikes.collectAsStateWithLifecycle()
    val download by viewModel.download.collectAsStateWithLifecycle()
    val subscribed by viewModel.isSubscribed.collectAsStateWithLifecycle()
    val liked by viewModel.isLiked.collectAsStateWithLifecycle()
    val comments by viewModel.comments.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val videoActions = LocalVideoActions.current

    when (val current = state) {
        WatchUiState.Loading -> LoadingState(modifier)
        is WatchUiState.Error -> VideoErrorState(viewModel.videoId, current.error, onRetry = viewModel::retry, modifier)
        is WatchUiState.Ready -> {
            val details = current.details
            LaunchedEffect(viewModel) { viewModel.loadComments() }
            LazyColumn(modifier.fillMaxSize(), contentPadding = WindowInsets.navigationBars.asPaddingValues()) {
                item(key = "header") {
                    VideoHeader(
                        details = details,
                        onChannelClick = onChannelClick,
                        onShare = { context.shareVideo(details.id, details.title) },
                        onShowDescription = { panels.open = Panel.DESCRIPTION },
                        liked = liked,
                        onLike = viewModel::toggleLike,
                        dislikes = dislikes,
                        download = download,
                        onDownload = {
                            when (download?.state) {
                                DownloadState.DONE, DownloadState.QUEUED, DownloadState.RUNNING -> panels.open = Panel.DELETE_DOWNLOAD
                                else -> {
                                    panels.downloadOptions = viewModel.downloadOptions()
                                    panels.open = Panel.DOWNLOAD
                                }
                            }
                        },
                        subscribed = subscribed,
                        onToggleSubscription = viewModel::toggleSubscription,
                        onSave = videoActions?.let { actions -> { actions.saveToPlaylist(details.toSummary()) } },
                    )
                }
                item(key = "comments") { CommentsTeaser(comments, onClick = { panels.open = Panel.COMMENTS }) }
                items(details.related.distinctBy { it.id }, key = { "related-${it.id}" }) { video ->
                    VideoCard(
                        video,
                        onClick = { if (video.isShort) onShortClick(video.id) else onVideoClick(video.id) },
                        onChannelClick = onChannelClick,
                    )
                }
            }
            WatchPagePanels(viewModel, panels, details, onVideoClick, onChannelClick)
        }
    }
}

@Composable
private fun WatchPagePanels(
    viewModel: WatchViewModel,
    panels: WatchPanels,
    details: VideoDetails,
    onVideoClick: (String) -> Unit,
    onChannelClick: (String) -> Unit,
) {
    val context = LocalContext.current
    // Progress and "finished" notifications need this on Android 13+; downloads work without it.
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val onLink = { url: String ->
        // Links to this video (timestamps) seek; links to other videos open them in-app.
        val linkedId = YouTubeIds.extractVideoId(url)
        when {
            linkedId == viewModel.videoId -> {
                timestampSeconds(url)?.let { viewModel.seekTo(it * 1000) }
                panels.close()
            }
            linkedId != null -> onVideoClick(linkedId)
        }
        linkedId != null
    }
    when (panels.open) {
        Panel.DESCRIPTION -> DescriptionSheet(details, onLink = onLink, onDismiss = panels::close)
        Panel.COMMENTS -> {
            val comments by viewModel.comments.collectAsStateWithLifecycle()
            CommentsSheet(
                state = comments,
                onLoadMore = viewModel::loadMoreComments,
                onLoadReplies = viewModel::loadReplies,
                onRetry = viewModel::loadComments,
                onDismiss = panels::close,
                onLink = onLink,
                onAuthorClick = {
                    panels.close()
                    onChannelClick(it)
                },
            )
        }
        Panel.DOWNLOAD -> DownloadSheet(
            options = panels.downloadOptions,
            onSelect = { option ->
                panels.close()
                viewModel.startDownload(option)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                Toast.makeText(context, R.string.feature_watch_download_started, Toast.LENGTH_SHORT).show()
            },
            onDismiss = panels::close,
        )
        Panel.DELETE_DOWNLOAD -> AlertDialog(
            onDismissRequest = panels::close,
            title = { Text(stringResource(R.string.feature_watch_download_delete_title)) },
            confirmButton = {
                TextButton(onClick = {
                    panels.close()
                    viewModel.deleteDownload()
                }) { Text(stringResource(R.string.feature_watch_download_delete)) }
            },
            dismissButton = {
                TextButton(onClick = panels::close) { Text(stringResource(android.R.string.cancel)) }
            },
        )
        else -> Unit
    }
}

/** The controls over the video, and the sheets they open. */
@Composable
internal fun WatchControls(
    viewModel: WatchViewModel,
    controller: PlayerSheetViewModel,
    panels: WatchPanels,
    state: PlayerUiState,
    visible: Boolean,
    fullscreen: FullscreenState,
    isFullscreen: Boolean,
    zoomToFill: Boolean,
    onZoomToFill: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val details = (uiState as? WatchUiState.Ready)?.details
    val ownsPlayer by viewModel.ownsPlayerState.collectAsStateWithLifecycle(viewModel.ownsPlayer)
    val skipRanges by viewModel.skipRanges.collectAsStateWithLifecycle()
    val captions by viewModel.captions.collectAsStateWithLifecycle()
    val holdSpeed by viewModel.holdSpeed.collectAsStateWithLifecycle()
    val seekStepSeconds by viewModel.seekStepSeconds.collectAsStateWithLifecycle()
    val next by viewModel.nextVideo.collectAsStateWithLifecycle()
    val upNext by controller.upNext.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.skips.collect { event ->
            val label = context.getString(segmentLabel(event.range.category))
            Toast.makeText(context, context.getString(R.string.feature_watch_skipped, label), Toast.LENGTH_SHORT).show()
        }
    }
    // Replayed or sought back from its end: it's being watched again, so nothing is up next.
    LaunchedEffect(state.isPlaying) { if (state.isPlaying) controller.cancelUpNext() }

    if (!ownsPlayer) {
        // The player still shows the previous video; cover it until this one takes over.
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AsyncImage(
                "https://i.ytimg.com/vi/${viewModel.videoId}/hqdefault.jpg",
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
    // Without its frames there's nothing to put in a film strip.
    val storyboard = details?.storyboard?.takeIf { it.frameAt(0) != null && it.frameWidth > 0 && it.frameHeight > 0 }
    val preciseSeekFrom = panels.preciseSeekFrom.takeIf { storyboard != null && ownsPlayer && state.durationMs > 0 }
    val fullscreenProgressLine by viewModel.fullscreenProgressLine.collectAsStateWithLifecycle()
    PlayerOverlay(
        player = controller.player,
        state = state,
        title = details?.title,
        isFullscreen = isFullscreen,
        onToggleFullscreen = fullscreen::toggle,
        onBack = onBack,
        onSettings = if (details != null) ({ panels.open = Panel.SETTINGS }) else null,
        zoomToFill = zoomToFill,
        onZoomToFill = onZoomToFill,
        skipRanges = skipRanges,
        chapters = details?.chapters.orEmpty(),
        storyboard = details?.storyboard,
        onPreciseSeek = if (storyboard != null) ({ panels.preciseSeekFrom = it }) else null,
        captions = captions.cues,
        onCaptions = if (captions.tracks.isNotEmpty()) ({ panels.open = Panel.CAPTIONS }) else null,
        captionsOn = captions.selected != null,
        showControls = visible && preciseSeekFrom == null,
        fullscreenProgressLine = fullscreenProgressLine,
        isLoaded = ownsPlayer || uiState is WatchUiState.Error,
        seekStepSeconds = seekStepSeconds,
        holdSpeed = holdSpeed,
        onHold = viewModel::hold,
        onPrevious = { viewModel.previous()?.let(controller::open) },
        onNext = next?.let { video ->
            {
                viewModel.moveTo(video.id)
                controller.open(video.id)
            }
        },
        upNext = upNext,
        onPlayNext = controller::playNextNow,
        onCancelNext = controller::cancelUpNext,
    )
    if (visible && preciseSeekFrom != null && storyboard != null) {
        FilmStrip(controller.player, storyboard, preciseSeekFrom, state.durationMs, onDone = { panels.preciseSeekFrom = null })
    }
    LaunchedEffect(isFullscreen) { if (!isFullscreen) panels.showSuggestions = false }
    AnimatedVisibility(
        visible = visible && isFullscreen && panels.showSuggestions,
        enter = fadeIn() + slideInVertically { it / 3 },
        exit = fadeOut() + slideOutVertically { it / 3 },
    ) {
        Suggestions(
            videos = details?.related.orEmpty().filter { !it.isShort && it.id != viewModel.videoId }.distinctBy { it.id },
            onVideoClick = { id ->
                viewModel.moveTo(id)
                controller.open(id)
            },
            onDismiss = { panels.showSuggestions = false },
        )
    }
    PlayerPanels(viewModel, panels, captions)
}

@Composable
private fun PlayerPanels(viewModel: WatchViewModel, panels: WatchPanels, captions: CaptionsState) {
    val quality by viewModel.quality.collectAsStateWithLifecycle()
    val speed by viewModel.speed.collectAsStateWithLifecycle()
    val speedRange by viewModel.speedRange.collectAsStateWithLifecycle()
    val sleepTimer by viewModel.sleepTimer.collectAsStateWithLifecycle()
    val autoplay by viewModel.autoplayNext.collectAsStateWithLifecycle()
    val ambientMode by viewModel.ambientMode.collectAsStateWithLifecycle()
    when (panels.open) {
        Panel.SETTINGS -> PlayerSettingsSheet(
            quality = quality,
            speed = speed,
            captions = captions,
            sleepTimer = sleepTimer,
            autoplay = autoplay,
            ambientMode = ambientMode,
            onQuality = { panels.open = Panel.QUALITY },
            onSpeed = { panels.open = Panel.SPEED },
            onCaptions = { panels.open = Panel.CAPTIONS },
            onSleepTimer = { panels.open = Panel.SLEEP_TIMER },
            onAutoplay = viewModel::setAutoplayNext,
            onAmbientMode = viewModel::setAmbientMode,
            onDismiss = panels::close,
        )
        Panel.QUALITY -> QualitySheet(
            state = quality,
            onSelect = {
                viewModel.setQuality(it)
                panels.close()
            },
            onDismiss = panels::close,
        )
        Panel.SPEED -> SpeedSheet(speed = speed, range = speedRange, onSpeed = viewModel::setSpeed, onDismiss = panels::close)
        Panel.CAPTIONS -> CaptionsSheet(
            state = captions,
            onSelect = {
                viewModel.setCaptions(it)
                panels.close()
            },
            onDismiss = panels::close,
        )
        Panel.SLEEP_TIMER -> SleepTimerSheet(
            selected = sleepTimer,
            onSelect = {
                viewModel.setSleepTimer(it)
                panels.close()
            },
            onDismiss = panels::close,
        )
        else -> Unit
    }
}

/** Reads `t=90`, `t=90s` or `t=1m30s` from a YouTube link. */
internal fun timestampSeconds(url: String): Long? {
    val value = Regex("[?&#]t=([0-9hms]+)").find(url)?.groupValues?.get(1) ?: return null
    value.toLongOrNull()?.let { return it }
    val parts = Regex("(\\d+)([hms])").findAll(value).toList()
    if (parts.isEmpty()) return null
    return parts.sumOf { match ->
        val amount = match.groupValues[1].toLong()
        when (match.groupValues[2]) {
            "h" -> amount * 3600
            "m" -> amount * 60
            else -> amount
        }
    }
}

private fun segmentLabel(category: String): Int = when (category) {
    "sponsor" -> R.string.feature_watch_segment_sponsor
    "selfpromo" -> R.string.feature_watch_segment_selfpromo
    "interaction" -> R.string.feature_watch_segment_interaction
    "intro" -> R.string.feature_watch_segment_intro
    "outro" -> R.string.feature_watch_segment_outro
    "preview" -> R.string.feature_watch_segment_preview
    "music_offtopic" -> R.string.feature_watch_segment_music_offtopic
    "filler" -> R.string.feature_watch_segment_filler
    else -> R.string.feature_watch_segment_other
}

/**
 * Fullscreen follows the device on phones: landscape is fullscreen. The button (and back, in
 * fullscreen) lock the orientation the way YouTube does, until the page is left.
 */
internal class FullscreenState(
    private val activity: Activity?,
    private val isPhone: Boolean,
    private val get: () -> Boolean,
    private val set: (Boolean) -> Unit,
) {
    val isFullscreen: Boolean get() = get()

    fun toggle() = update(!isFullscreen)

    fun enter() = update(true)

    fun exit() = update(false)

    private fun update(fullscreen: Boolean) {
        set(fullscreen)
        if (isPhone) {
            activity?.requestedOrientation = if (fullscreen) {
                ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
            }
        }
    }
}

/** @param enabled false while the player floats: the app under it turns freely, with its system bars. */
@Composable
internal fun rememberFullscreenState(activity: Activity?, enabled: Boolean): FullscreenState {
    val configuration = LocalConfiguration.current
    val isPhone = configuration.smallestScreenWidthDp < 600
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    val state = remember(activity, isPhone) { FullscreenState(activity, isPhone, { fullscreen }, { fullscreen = it }) }

    LaunchedEffect(isLandscape, isPhone, enabled) {
        fullscreen = enabled && if (isPhone) isLandscape else fullscreen
    }
    // Composed only when needed: the newest handler gets back first.
    if (fullscreen && enabled) BackHandler { state.exit() }

    // Hide the system bars while fullscreen; restore everything when the page goes away.
    DisposableEffect(activity, fullscreen) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        if (fullscreen) {
            controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { controller?.show(WindowInsetsCompat.Type.systemBars()) }
    }
    DisposableEffect(activity, enabled) {
        onDispose { activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }
    return state
}

/** List form of the watch page's video, for the save sheet. */
internal fun com.utube.core.extractor.model.VideoDetails.toSummary() = com.utube.core.extractor.model.VideoSummary(
    id = id,
    title = title,
    channelName = channel.name,
    channelId = channel.id,
    thumbnails = thumbnails,
    durationSeconds = durationSeconds,
    viewCount = viewCount,
    uploadedText = uploadedText,
    isShort = isShort,
    isLive = isLive,
    isChannelVerified = channel.isVerified,
    channelAvatars = channel.avatars,
    uploadDate = uploadDate,
)
