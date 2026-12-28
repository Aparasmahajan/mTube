package com.utube.video.navigation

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
import com.utube.feature.shorts.navigation.navigateToShort
import com.utube.feature.shorts.navigation.shortsScreen
import com.utube.feature.settings.navigation.settingsScreen
import com.utube.feature.subscriptions.navigation.subscriptionsScreen

/**
 * Features don't know about each other; cross-feature navigation is wired here. The player isn't a
 * destination: it lies over all of them, and [onVideoClick] opens it.
 */
@Composable
fun VideoNavHost(
    navController: NavHostController,
    onVideoClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val openShort: (String) -> Unit = { navController.navigateToShort(it) }
    val openChannel: (String) -> Unit = { navController.navigateToChannel(it) }

    NavHost(
        navController = navController,
        startDestination = HomeRoute,
        modifier = modifier,
        // Quick cross-fades between pages (the default is a slow 700 ms fade).
        enterTransition = { fadeIn(tween(PAGE_FADE_MS)) },
        exitTransition = { fadeOut(tween(PAGE_FADE_MS)) },
        popEnterTransition = { fadeIn(tween(PAGE_FADE_MS)) },
        popExitTransition = { fadeOut(tween(PAGE_FADE_MS)) },
    ) {
        homeScreen(onVideoClick = onVideoClick, onChannelClick = openChannel, onShortClick = openShort)
        shortsScreen(onBack = { navController.navigateUp() }, onChannelClick = openChannel, onVideoClick = onVideoClick)
        subscriptionsScreen(
            onVideoClick = onVideoClick,
            onShortClick = openShort,
            onChannelClick = openChannel,
            onImport = { navController.navigateToSettings() },
        )
        libraryScreen(
            onVideoClick = onVideoClick,
            onChannelClick = openChannel,
            onHistoryClick = { navController.navigateToHistory() },
            onPlaylistClick = { navController.navigateToPlaylist(it) },
            onDownloadsClick = { navController.navigateToDownloads() },
            onBack = navController::navigateUp,
        )
        searchScreen(
            onBack = navController::navigateUp,
            onVideoClick = onVideoClick,
            onChannelClick = openChannel,
            onPlaylistClick = { navController.navigateToYoutubePlaylist(it) },
        )
        channelScreen(onVideoClick = onVideoClick)
        downloadsScreen(onVideoClick = onVideoClick)
        settingsScreen(onSignIn = { navController.navigateToYouTubeSignIn() })
        youTubeSignInScreen(onDone = navController::navigateUp)
    }
}

private const val PAGE_FADE_MS = 150
