package com.utube.video.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import com.utube.feature.channel.navigation.channelScreen
import com.utube.feature.channel.navigation.navigateToChannel
import com.utube.feature.downloads.navigation.downloadsScreen
import com.utube.feature.downloads.navigation.navigateToDownloads
import com.utube.feature.home.navigation.HomeRoute
import com.utube.feature.home.navigation.homeScreen
import com.utube.feature.library.navigation.libraryScreen
import com.utube.feature.library.navigation.navigateToHistory
import com.utube.feature.library.navigation.navigateToPlaylist
import com.utube.feature.library.navigation.navigateToYoutubePlaylist
import com.utube.feature.settings.navigation.navigateToSettings
import com.utube.feature.settings.navigation.navigateToYouTubeSignIn
import com.utube.feature.settings.navigation.youTubeSignInScreen
import com.utube.feature.search.navigation.searchScreen
import com.utube.feature.shorts.navigation.shortsScreen
import com.utube.feature.settings.navigation.settingsScreen
import com.utube.feature.subscriptions.navigation.subscriptionsScreen
import com.utube.feature.watch.navigation.isWatch
import com.utube.feature.watch.navigation.minimizeWatch
import com.utube.feature.watch.navigation.navigateToWatch
import com.utube.feature.watch.navigation.watchScreen

/** Features don't know about each other; cross-feature navigation is wired here. */
@Composable
fun VideoNavHost(
    navController: NavHostController,
    modifier: Modifier = Modifier,
) {
    val openVideo: (String) -> Unit = { navController.navigateToWatch(it) }
    val openChannel: (String) -> Unit = { navController.navigateToChannel(it) }

    NavHost(
        navController = navController,
        startDestination = HomeRoute,
        modifier = modifier,
        // Quick cross-fades between pages (the default is a slow 700 ms fade); the page under the
        // player stays put while the player slides over it.
        enterTransition = { fadeIn(tween(PAGE_FADE_MS)) },
        exitTransition = { if (targetState.isWatch()) ExitTransition.KeepUntilTransitionsFinished else fadeOut(tween(PAGE_FADE_MS)) },
        popEnterTransition = { if (initialState.isWatch()) EnterTransition.None else fadeIn(tween(PAGE_FADE_MS)) },
        popExitTransition = { fadeOut(tween(PAGE_FADE_MS)) },
    ) {
        homeScreen(onVideoClick = openVideo, onChannelClick = openChannel)
        shortsScreen(onChannelClick = openChannel)
        subscriptionsScreen(
            onVideoClick = openVideo,
            onChannelClick = openChannel,
            onImport = { navController.navigateToSettings() },
        )
        libraryScreen(
            onVideoClick = openVideo,
            onChannelClick = openChannel,
            onHistoryClick = { navController.navigateToHistory() },
            onPlaylistClick = { navController.navigateToPlaylist(it) },
            onDownloadsClick = { navController.navigateToDownloads() },
            onBack = navController::navigateUp,
        )
        searchScreen(
            onBack = navController::navigateUp,
            onVideoClick = openVideo,
            onChannelClick = openChannel,
            onPlaylistClick = { navController.navigateToYoutubePlaylist(it) },
        )
        watchScreen(
            onBack = navController::minimizeWatch,
            onVideoClick = openVideo,
            // As on YouTube, the player minimizes and the channel opens over the previous page.
            onChannelClick = {
                navController.minimizeWatch()
                openChannel(it)
            },
        )
        channelScreen(onVideoClick = openVideo)
        downloadsScreen(onVideoClick = openVideo)
        settingsScreen(onSignIn = { navController.navigateToYouTubeSignIn() })
        youTubeSignInScreen(onDone = navController::navigateUp)
    }
}

private const val PAGE_FADE_MS = 150
