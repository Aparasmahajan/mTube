package com.utube.feature.shorts

import android.view.LayoutInflater
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.utube.core.extractor.model.VideoDetails
import com.utube.core.extractor.model.VideoLink
import com.utube.core.extractor.model.VideoSummary
import com.utube.core.ui.R as CoreUiR
import com.utube.core.ui.component.Avatar
import com.utube.core.ui.component.LocalVideoActions
import com.utube.core.ui.component.openInYouTube
import com.utube.core.ui.component.SubscribeButton
import com.utube.core.ui.component.VideoMenu
import com.utube.core.ui.component.bestUrl
import com.utube.core.ui.component.shareVideo
import com.utube.core.ui.format.formatCompactCount
import com.utube.core.ui.format.speedLabel
import com.utube.core.ui.theme.BrandRed
import com.utube.core.ui.theme.UTubeTheme
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * One Short. Tap pauses, double-tap likes, press and hold plays at double speed; the actions run
 * down the right side and the channel and title sit at the bottom left.
 */
@OptIn(UnstableApi::class)
@Composable
internal fun ShortPage(
    short: VideoSummary,
    details: VideoDetails?,
    player: Player?,
    isCurrent: Boolean,
    isFailed: Boolean,
    isAgeRestricted: Boolean,
    isLiked: Boolean,
    isSubscribed: Boolean,
    speed: ShortsSpeed,
    clearScreen: Boolean,
    onClearScreen: (Boolean) -> Unit,
    onLike: () -> Unit,
    onToggleLike: () -> Unit,
    onToggleSubscription: () -> Unit,
    onComments: () -> Unit,
    onChannelClick: () -> Unit,
    fullVideo: VideoLink?,
    onFullVideo: (String) -> Unit,
) {
    val state = rememberShortState(player, isCurrent)
    val currentPlayer by rememberUpdatedState(player)
    val currentOnLike by rememberUpdatedState(onLike)
    val isCleared by rememberUpdatedState(clearScreen)
    val currentSpeed by rememberUpdatedState(speed)
    var fast by remember { mutableStateOf(false) }
    var heart by remember { mutableStateOf(Offset.Zero) }
    var hearts by remember { mutableIntStateOf(0) }

    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        tryAwaitRelease()
                        if (fast) {
                            fast = false
                            currentPlayer?.setPlaybackSpeed(currentSpeed.current)
                        }
                    },
                    onLongPress = {
                        fast = true
                        currentPlayer?.setPlaybackSpeed(currentSpeed.hold)
                    },
                    onDoubleTap = {
                        heart = it
                        hearts++
                        currentOnLike()
                    },
                    onTap = {
                        // With the screen cleared, a tap brings everything back instead of pausing.
                        if (isCleared) onClearScreen(false) else currentPlayer?.run { if (playWhenReady) pause() else play() }
                    },
                )
            },
    ) {
        if (!state.hasFrame) {
            AsyncImage(
                model = short.thumbnails.bestUrl(minWidth = 720),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (player != null) {
            AndroidView(
                factory = { context -> LayoutInflater.from(context).inflate(R.layout.feature_shorts_player, null) as PlayerView },
                update = { view ->
                    if (view.player !== player) view.player = player
                    view.keepScreenOn = state.isPlaying
                    // Fill the screen, except with videos too wide for that to leave much of them.
                    view.resizeMode = if (state.isWide) AspectRatioFrameLayout.RESIZE_MODE_FIT else AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                },
                onRelease = { view -> view.player = null },
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (!clearScreen) {
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(260.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f)))),
            )
            Description(short, details, isSubscribed, onToggleSubscription, onChannelClick, fullVideo, onFullVideo, Modifier.align(Alignment.BottomStart))
            Actions(
                short = details?.let { short.completedWith(it) } ?: short,
                likes = details?.likeCount,
                isLiked = isLiked,
                onToggleLike = onToggleLike,
                onComments = onComments,
                onClearScreen = { onClearScreen(true) },
                modifier = Modifier.align(Alignment.BottomEnd),
            )
            if (player != null && isCurrent) ShortProgress(state, player, Modifier.align(Alignment.BottomStart))
        }

        when {
            isAgeRestricted -> AgeRestricted(short.id, Modifier.align(Alignment.Center))
            isFailed -> Text(stringResource(R.string.feature_shorts_failed), color = Color.White, modifier = Modifier.align(Alignment.Center))
            isCurrent && (player == null || state.isBuffering) -> CircularProgressIndicator(color = Color.White, modifier = Modifier.align(Alignment.Center))
            isCurrent && state.isPaused -> Icon(
                Icons.Filled.PlayArrow,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.8f),
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(72.dp)
                    .background(Color.Black.copy(alpha = 0.35f), CircleShape)
                    .padding(12.dp),
            )
        }
        AnimatedVisibility(fast, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 16.dp), enter = fadeIn(), exit = fadeOut()) {
            Text(
                speedLabel(speed.hold),
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
        HeartBurst(hearts, heart)
    }
}

/** The feed often has only an id and a picture; the rest comes with the video's details. */
private fun VideoSummary.completedWith(details: VideoDetails) = copy(
    title = title.ifBlank { details.title },
    channelName = channelName ?: details.channel.name,
    channelId = channelId ?: details.channel.id,
)

@Composable
private fun Description(
    short: VideoSummary,
    details: VideoDetails?,
    isSubscribed: Boolean,
    onToggleSubscription: () -> Unit,
    onChannelClick: () -> Unit,
    fullVideo: VideoLink?,
    onFullVideo: (String) -> Unit,
    modifier: Modifier,
) {
    val channelName = short.channelName ?: details?.channel?.name
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier.fillMaxWidth().padding(start = 12.dp, end = 80.dp, bottom = 24.dp),
    ) {
        if (channelName != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Avatar(
                    details?.channel?.avatars.orEmpty().ifEmpty { short.channelAvatars },
                    Modifier.size(32.dp).clickable(onClick = onChannelClick),
                    name = channelName,
                )
                Text(
                    channelName,
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall.copy(shadow = TEXT_SHADOW),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).clickable(onClick = onChannelClick),
                )
                if (details?.channel?.id != null) {
                    // Over dark video, whatever the app's theme.
                    UTubeTheme(darkTheme = true, dynamicColor = false) { SubscribeButton(isSubscribed, onToggleSubscription) }
                }
            }
        }
        val title = short.title.ifBlank { details?.title.orEmpty() }
        if (title.isNotBlank()) {
            Text(
                title,
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium.copy(shadow = TEXT_SHADOW),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (fullVideo != null) FullVideoLink(fullVideo, onClick = { onFullVideo(fullVideo.videoId) })
    }
}

/** The video this Short is from, by its title, as on YouTube. */
@Composable
private fun FullVideoLink(video: VideoLink, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(onClickLabel = stringResource(R.string.feature_shorts_full_video), role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Icon(Icons.Filled.PlayArrow, stringResource(R.string.feature_shorts_full_video), tint = Color.White, modifier = Modifier.size(18.dp))
        Text(
            video.title.ifBlank { stringResource(R.string.feature_shorts_full_video) },
            color = Color.White,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun Actions(
    short: VideoSummary,
    likes: Long?,
    isLiked: Boolean,
    onToggleLike: () -> Unit,
    onComments: () -> Unit,
    onClearScreen: () -> Unit,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val videoActions = LocalVideoActions.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier.padding(end = 6.dp, bottom = 24.dp),
    ) {
        Action(
            if (isLiked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
            label = likes?.let { formatCompactCount(if (isLiked) it + 1 else it) } ?: stringResource(R.string.feature_shorts_like),
            description = stringResource(if (isLiked) R.string.feature_shorts_unlike else R.string.feature_shorts_like),
            tint = if (isLiked) BrandRed else Color.White,
            onClick = onToggleLike,
        )
        Action(Icons.AutoMirrored.Filled.Comment, stringResource(R.string.feature_shorts_comments), onClick = onComments)
        if (videoActions != null) {
            Action(Icons.AutoMirrored.Filled.PlaylistAdd, stringResource(R.string.feature_shorts_save), onClick = { videoActions.saveToPlaylist(short) })
        }
        Action(
            Icons.AutoMirrored.Filled.Reply,
            stringResource(R.string.feature_shorts_share),
            mirrored = true,
            onClick = { context.shareVideo(short.id, short.title) },
        )
        VideoMenu(short, tint = Color.White) { dismiss ->
            DropdownMenuItem(
                text = { Text(stringResource(R.string.feature_shorts_clear_screen)) },
                leadingIcon = { Icon(Icons.Outlined.Fullscreen, contentDescription = null) },
                onClick = {
                    dismiss()
                    onClearScreen()
                },
            )
        }
    }
}

@Composable
private fun Action(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    description: String? = null,
    tint: Color = Color.White,
    mirrored: Boolean = false,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Icon(
            icon,
            contentDescription = description,
            tint = tint,
            modifier = Modifier.size(30.dp).graphicsLayer { if (mirrored) scaleX = -1f },
        )
        Text(label, color = Color.White, style = MaterialTheme.typography.labelSmall.copy(shadow = TEXT_SHADOW), maxLines = 1)
    }
}

/** A heart that pops where the Short was double-tapped, and floats off. */
@Composable
private fun HeartBurst(count: Int, at: Offset) {
    if (count == 0) return
    val scale = remember(count) { Animatable(0.3f) }
    val fade = remember(count) { Animatable(1f) }
    LaunchedEffect(count) {
        scale.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium))
        fade.animateTo(0f, tween(300))
    }
    Icon(
        Icons.Filled.Favorite,
        contentDescription = null,
        tint = BrandRed,
        modifier = Modifier
            .offset { IntOffset(at.x.roundToInt() - 48.dp.roundToPx(), at.y.roundToInt() - 48.dp.roundToPx()) }
            .size(96.dp)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                alpha = fade.value
                translationY = -(1 - fade.value) * 60.dp.toPx()
            },
    )
}

/** Thin progress line along the bottom; drag it to scrub. */
@Composable
private fun ShortProgress(state: ShortState, player: Player, modifier: Modifier) {
    var scrub by remember { mutableStateOf<Float?>(null) }
    val currentPlayer by rememberUpdatedState(player)
    Canvas(
        modifier
            .fillMaxWidth()
            .height(20.dp)
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { scrub = (it.x / size.width).coerceIn(0f, 1f) },
                    onDragEnd = {
                        scrub?.let { currentPlayer.seekTo((it * currentPlayer.duration.coerceAtLeast(0)).toLong()) }
                        scrub = null
                    },
                    onDragCancel = { scrub = null },
                ) { change, _ ->
                    change.consume()
                    scrub = (change.position.x / size.width).coerceIn(0f, 1f)
                }
            },
    ) {
        val thickness = (if (scrub != null) 6.dp else 2.dp).toPx()
        val top = Offset(0f, size.height - thickness)
        drawRect(Color.White.copy(alpha = 0.3f), top, size.copy(height = thickness))
        drawRect(BrandRed, top, size.copy(width = size.width * (scrub ?: state.progress), height = thickness))
    }
}

/** What the page shows of its player. */
@Stable
private class ShortState {
    var isPlaying by mutableStateOf(false)
    var isPaused by mutableStateOf(false)
    var isBuffering by mutableStateOf(false)
    var hasFrame by mutableStateOf(false)
    var isWide by mutableStateOf(false)
    var progress by mutableFloatStateOf(0f)

    fun update(player: Player) {
        isPlaying = player.isPlaying
        isPaused = !player.playWhenReady
        isBuffering = player.playWhenReady && player.playbackState == Player.STATE_BUFFERING
        val size = player.videoSize
        if (size != VideoSize.UNKNOWN && size.height > 0) isWide = size.width.toFloat() / size.height > WIDEST_TO_FILL
    }
}

@Composable
private fun rememberShortState(player: Player?, isCurrent: Boolean): ShortState {
    val state = remember(player) { ShortState() }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) = state.update(player)

            override fun onRenderedFirstFrame() {
                state.hasFrame = true
            }
        }
        player?.addListener(listener)
        player?.let(state::update)
        onDispose { player?.removeListener(listener) }
    }
    LaunchedEffect(player, isCurrent) {
        while (isActive && isCurrent && player != null) {
            val duration = player.duration
            state.progress = if (duration > 0) (player.currentPosition.toFloat() / duration).coerceIn(0f, 1f) else 0f
            delay(PROGRESS_INTERVAL_MS)
        }
    }
    return state
}

private const val PROGRESS_INTERVAL_MS = 60L

/** Width over height; 9:16 is 0.56 and 4:5 is 0.8. */
private const val WIDEST_TO_FILL = 0.7f
private val TEXT_SHADOW = Shadow(Color.Black.copy(alpha = 0.5f), Offset(0f, 1f), blurRadius = 4f)

/** Only YouTube itself can confirm the viewer's age. */
@Composable
private fun AgeRestricted(videoId: String, modifier: Modifier) {
    val context = LocalContext.current
    Column(modifier.padding(horizontal = 48.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
        Text(stringResource(CoreUiR.string.core_ui_error_age_restricted), color = Color.White, textAlign = TextAlign.Center)
        FilledTonalButton(onClick = { context.openInYouTube(videoId) }) { Text(stringResource(CoreUiR.string.core_ui_open_in_youtube)) }
    }
}
