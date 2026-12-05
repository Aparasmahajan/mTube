package com.utube.feature.watch

import android.app.Activity
import android.content.pm.ActivityInfo
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import com.utube.core.download.DownloadOption
import com.utube.core.download.DownloadState
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utube.core.extractor.YouTubeIds
import com.utube.core.ui.component.ErrorState
import com.utube.core.ui.component.LoadingState
import com.utube.core.ui.component.VideoCard
import com.utube.core.ui.component.LocalVideoActions
import com.utube.core.ui.component.shareVideo
import com.utube.core.ui.gesture.swipeGestures
import com.utube.core.ui.pip.PipHost
import com.utube.core.ui.pip.findActivity
import com.utube.core.ui.pip.pipAspectRatio
import com.utube.core.ui.pip.rememberIsInPipMode
import com.utube.feature.watch.player.VideoPlayer
import com.utube.feature.watch.player.rememberPlayerUiState

@Composable
internal fun WatchScreen(
    onBack: () -> Unit,
    onVideoClick: (String) -> Unit,
    onChannelClick: (String) -> Unit,
    viewModel: WatchViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val quality by viewModel.quality.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val playerState = rememberPlayerUiState(viewModel.player)
    val skipRanges by viewModel.skipRanges.collectAsStateWithLifecycle()
    val dislikes by viewModel.dislikes.collectAsStateWithLifecycle()
    val download by viewModel.download.collectAsStateWithLifecycle()
    val subscribed by viewModel.isSubscribed.collectAsStateWithLifecycle()
    val videoActions = LocalVideoActions.current
    var downloadOptions by remember { mutableStateOf<List<DownloadOption>?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    // Progress and "finished" notifications need this on Android 13+; downloads work without it.
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val inPip = rememberIsInPipMode()

    // While this page's video plays, leaving the app shrinks it into a PiP window.
    val pipHost = activity as? PipHost
    val ownsPlayer by viewModel.ownsPlayerState.collectAsStateWithLifecycle()
    DisposableEffect(pipHost, playerState.wantsToPlay, ownsPlayer, playerState.videoWidth, playerState.videoHeight) {
        pipHost?.setPipEligible(
            owner = viewModel,
            eligible = playerState.wantsToPlay && ownsPlayer,
            aspectRatio = pipAspectRatio(playerState.videoWidth, playerState.videoHeight),
        )
        onDispose { pipHost?.setPipEligible(viewModel, false, null) }
    }
    LaunchedEffect(viewModel) {
        viewModel.skips.collect { event ->
            val label = context.getString(segmentLabel(event.range.category))
            Toast.makeText(context, context.getString(R.string.feature_watch_skipped, label), Toast.LENGTH_SHORT).show()
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_START) { viewModel.onScreenStarted() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        // Rotation keeps the activity (configChanges), but multi-window or other config changes may not.
        if (activity?.isChangingConfigurations != true) viewModel.onScreenStopped()
    }

    val fullscreen = rememberFullscreenState(activity)
    var sheet by rememberSaveable { mutableStateOf(PlayerSheet.NONE) }
    val speed by viewModel.speed.collectAsStateWithLifecycle()
    val speedRange by viewModel.speedRange.collectAsStateWithLifecycle()
    val holdSpeed by viewModel.holdSpeed.collectAsStateWithLifecycle()
    val seekStepSeconds by viewModel.seekStepSeconds.collectAsStateWithLifecycle()
    val nextVideoId by viewModel.nextVideoId.collectAsStateWithLifecycle()
    // Videos opened from here replace this page and are remembered for Previous.
    val openVideo = { id: String ->
        viewModel.moveTo(id)
        onVideoClick(id)
    }

    var showDescription by rememberSaveable { mutableStateOf(false) }
    val details = (state as? WatchUiState.Ready)?.details
    val onLink = { url: String ->
        // Links to this video (timestamps) seek; links to other videos open them in-app.
        val linkedId = YouTubeIds.extractVideoId(url)
        when {
            linkedId == viewModel.videoId -> {
                timestampSeconds(url)?.let { viewModel.seekTo(it * 1000) }
                showDescription = false
            }
            linkedId != null -> openVideo(linkedId)
        }
        linkedId != null
    }

    Column(Modifier.fillMaxSize()) {
        VideoPlayer(
            player = viewModel.player,
            title = details?.title,
            isFullscreen = fullscreen.isFullscreen,
            onToggleFullscreen = fullscreen::toggle,
            onBack = onBack,
            onSettings = if (details != null) ({ sheet = PlayerSheet.MENU }) else null,
            state = playerState,
            skipRanges = skipRanges,
            showControls = !inPip,
            seekStepSeconds = seekStepSeconds,
            holdSpeed = holdSpeed,
            onHold = viewModel::hold,
            onPrevious = { viewModel.previous()?.let(onVideoClick) },
            onNext = nextVideoId?.let { id -> { openVideo(id) } },
            modifier = if (fullscreen.isFullscreen || inPip) {
                Modifier.fillMaxSize()
            } else {
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
            }.swipeGestures(
                // As on YouTube: down minimizes (or leaves fullscreen), up goes fullscreen.
                enabled = !inPip,
                onSwipeDown = if (fullscreen.isFullscreen) fullscreen::exit else onBack,
                onSwipeUp = if (fullscreen.isFullscreen) null else fullscreen::toggle,
            ),
        )

        if (!fullscreen.isFullscreen && !inPip) {
            when (val current = state) {
                WatchUiState.Loading -> LoadingState()
                is WatchUiState.Error -> ErrorState(current.error, onRetry = viewModel::retry)
                is WatchUiState.Ready -> LazyColumn(Modifier.fillMaxSize()) {
                    item(key = "header") {
                        VideoHeader(
                            details = current.details,
                            onChannelClick = onChannelClick,
                            onShare = { context.shareVideo(current.details.id, current.details.title) },
                            onShowDescription = { showDescription = true },
                            dislikes = dislikes,
                            download = download,
                            onDownload = {
                                when (download?.state) {
                                    DownloadState.DONE, DownloadState.QUEUED, DownloadState.RUNNING -> confirmDelete = true
                                    else -> downloadOptions = viewModel.downloadOptions()
                                }
                            },
                            subscribed = subscribed,
                            onToggleSubscription = viewModel::toggleSubscription,
                            onSave = videoActions?.let { actions -> { actions.saveToPlaylist(current.details.toSummary()) } },
                        )
                    }
                    items(current.details.related.distinctBy { it.id }, key = { "related-${it.id}" }) { video ->
                        VideoCard(video, onClick = { openVideo(video.id) }, onChannelClick = onChannelClick)
                    }
                }
            }
        }
    }

    downloadOptions?.let { options ->
        DownloadSheet(
            options = options,
            onSelect = { option ->
                downloadOptions = null
                viewModel.startDownload(option)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                Toast.makeText(context, R.string.feature_watch_download_started, Toast.LENGTH_SHORT).show()
            },
            onDismiss = { downloadOptions = null },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.feature_watch_download_delete_title)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    viewModel.deleteDownload()
                }) { Text(stringResource(R.string.feature_watch_download_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }

    when (sheet) {
        PlayerSheet.NONE -> Unit
        PlayerSheet.MENU -> PlayerSettingsSheet(
            quality = quality,
            speed = speed,
            onQuality = { sheet = PlayerSheet.QUALITY },
            onSpeed = { sheet = PlayerSheet.SPEED },
            onDismiss = { sheet = PlayerSheet.NONE },
        )
        PlayerSheet.QUALITY -> QualitySheet(
            state = quality,
            onSelect = {
                viewModel.setQuality(it)
                sheet = PlayerSheet.NONE
            },
            onDismiss = { sheet = PlayerSheet.NONE },
        )
        PlayerSheet.SPEED -> SpeedSheet(
            speed = speed,
            range = speedRange,
            onSpeed = viewModel::setSpeed,
            onDismiss = { sheet = PlayerSheet.NONE },
        )
    }
    if (showDescription && details != null) {
        DescriptionSheet(details, onLink = onLink, onDismiss = { showDescription = false })
    }
}

/** Which player sheet is open. */
private enum class PlayerSheet { NONE, MENU, QUALITY, SPEED }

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

@Composable
private fun rememberFullscreenState(activity: Activity?): FullscreenState {
    val configuration = LocalConfiguration.current
    val isPhone = configuration.smallestScreenWidthDp < 600
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    val state = remember(activity, isPhone) { FullscreenState(activity, isPhone, { fullscreen }, { fullscreen = it }) }

    LaunchedEffect(isLandscape, isPhone) {
        if (isPhone) fullscreen = isLandscape
    }
    BackHandler(enabled = fullscreen) { state.exit() }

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
    DisposableEffect(activity) {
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
