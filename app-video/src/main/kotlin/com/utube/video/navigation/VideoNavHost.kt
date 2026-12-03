package com.utube.video.navigation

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
import com.utube.feature.settings.navigation.settingsScreen
import com.utube.feature.subscriptions.navigation.subscriptionsScreen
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
    ) {
        homeScreen(onVideoClick = openVideo, onChannelClick = openChannel)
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
        watchScreen(onBack = navController::navigateUp, onVideoClick = openVideo, onChannelClick = openChannel)
        channelScreen(onVideoClick = openVideo)
        downloadsScreen(onVideoClick = openVideo)
        settingsScreen(onSignIn = { navController.navigateToYouTubeSignIn() })
        youTubeSignInScreen(onDone = navController::navigateUp)
    }
}
