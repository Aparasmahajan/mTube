package com.utube.feature.shorts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utube.core.extractor.model.VideoSummary
import com.utube.core.ui.component.CommentsSheet
import com.utube.core.ui.component.LightStatusBarIcons
import com.utube.core.ui.component.OnTabReselected
import com.utube.core.ui.format.userMessage
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/** Shorts, as on YouTube: full screen, one per page, swipe up for the next. */
@Composable
internal fun ShortsScreen(
    onChannelClick: (String) -> Unit,
    /** Opens the full video a Short belongs to. */
    onVideoClick: (String) -> Unit,
    /** Null on the Shorts tab, which has nothing to go back to. */
    onBack: (() -> Unit)?,
    viewModel: ShortsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleStartEffect(viewModel) {
        viewModel.onScreenStarted()
        onStopOrDispose { viewModel.onScreenStopped() }
    }
    LightStatusBarIcons()

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        when (val current = state) {
            ShortsUiState.Loading -> CircularProgressIndicator(color = Color.White, modifier = Modifier.align(Alignment.Center))
            ShortsUiState.Empty -> Message(stringResource(R.string.feature_shorts_empty), stringResource(R.string.feature_shorts_refresh)) {
                viewModel.load(refresh = true)
            }
            is ShortsUiState.Error -> Message(current.error.userMessage(LocalContext.current), stringResource(R.string.feature_shorts_retry)) {
                viewModel.load(refresh = true)
            }
            is ShortsUiState.Ready -> ShortsPager(current.shorts, viewModel, onChannelClick, onVideoClick, onBack)
        }
    }
}

@Composable
private fun ShortsPager(
    shorts: List<VideoSummary>,
    viewModel: ShortsViewModel,
    onChannelClick: (String) -> Unit,
    onVideoClick: (String) -> Unit,
    onBack: (() -> Unit)?,
) {
    val loaded by viewModel.loaded.collectAsStateWithLifecycle()
    val liked by viewModel.likedIds.collectAsStateWithLifecycle()
    val subscribed by viewModel.subscribedChannels.collectAsStateWithLifecycle()
    var commentsFor by rememberSaveable { mutableStateOf<String?>(null) }
    var clearScreen by rememberSaveable { mutableStateOf(false) }
    val speed by viewModel.speed.collectAsStateWithLifecycle()
    var choosingSpeed by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    if (onBack == null) OnTabReselected { viewModel.load(refresh = true) }

    val currentShorts by rememberUpdatedState(shorts)
    val pagerState = rememberPagerState { currentShorts.size }
    LaunchedEffect(pagerState) {
        // The page in view changes halfway through a swipe, so the next Short starts right then.
        // By id: hiding a Short puts another on the same page.
        snapshotFlow { currentShorts.getOrNull(pagerState.currentPage)?.id }
            .filterNotNull()
            .distinctUntilChanged()
            .collect(viewModel::onShortShown)
    }

    VerticalPager(
        state = pagerState,
        beyondViewportPageCount = 1,
        key = { shorts[it].id },
        flingBehavior = PagerDefaults.flingBehavior(pagerState, snapPositionalThreshold = 0.25f),
        modifier = Modifier.fillMaxSize(),
    ) { page ->
        val short = shorts[page]
        val details = loaded.details[short.id]
        val channelId = short.channelId ?: details?.channel?.id
        ShortPage(
            short = short,
            details = details,
            player = loaded.players[short.id],
            isCurrent = page == pagerState.currentPage,
            isFailed = short.id in loaded.failed,
            isAgeRestricted = short.id in loaded.ageRestricted,
            isLiked = short.id in liked,
            isSubscribed = channelId in subscribed,
            speed = speed,
            clearScreen = clearScreen,
            onClearScreen = { clearScreen = it },
            onLike = { viewModel.like(short.id) },
            onToggleLike = { viewModel.toggleLike(short.id) },
            onToggleSubscription = { viewModel.toggleSubscription(short.id) },
            onComments = {
                viewModel.openComments(short.id)
                commentsFor = short.id
            },
            onChannelClick = { channelId?.let(onChannelClick) },
            fullVideo = loaded.fullVideos[short.id],
            onFullVideo = onVideoClick,
        )
    }

    if (!clearScreen) {
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(4.dp),
        ) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.feature_shorts_back), tint = Color.White)
                }
            }
            Spacer(Modifier.weight(1f))
            SpeedButton(speed.current, onClick = { choosingSpeed = true })
            IconButton(onClick = {
                viewModel.load(refresh = true)
                scope.launch { pagerState.scrollToPage(0) }
            }) {
                Icon(Icons.Outlined.Refresh, stringResource(R.string.feature_shorts_refresh), tint = Color.White)
            }
        }
    }

    if (choosingSpeed) {
        ShortsSpeedSheet(speed, onSpeed = viewModel::setSpeed, onDismiss = { choosingSpeed = false })
    }

    commentsFor?.let { videoId ->
        val comments by viewModel.comments.collectAsStateWithLifecycle()
        LaunchedEffect(videoId) { viewModel.openComments(videoId) }
        CommentsSheet(
            state = comments,
            onLoadMore = viewModel::loadMoreComments,
            onLoadReplies = viewModel::loadReplies,
            onRetry = { viewModel.openComments(videoId) },
            onDismiss = { commentsFor = null },
            onAuthorClick = {
                commentsFor = null
                onChannelClick(it)
            },
        )
    }
}

@Composable
private fun Message(text: String, action: String, onAction: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
    ) {
        Text(text, color = Color.White, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        Button(onClick = onAction, modifier = Modifier.padding(top = 16.dp)) { Text(action) }
    }
}
