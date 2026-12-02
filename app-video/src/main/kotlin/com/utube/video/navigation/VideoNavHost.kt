package com.utube.video.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import com.utube.feature.channel.navigation.channelScreen
import com.utube.feature.downloads.navigation.downloadsScreen
import com.utube.feature.home.navigation.HomeRoute
import com.utube.feature.home.navigation.homeScreen
import com.utube.feature.library.navigation.libraryScreen
import com.utube.feature.search.navigation.searchScreen
import com.utube.feature.settings.navigation.settingsScreen
import com.utube.feature.subscriptions.navigation.subscriptionsScreen
import com.utube.feature.watch.navigation.watchScreen

@Composable
fun VideoNavHost(
    navController: NavHostController,
    modifier: Modifier = Modifier,
) {
    NavHost(
        navController = navController,
        startDestination = HomeRoute,
        modifier = modifier,
    ) {
        homeScreen()
        subscriptionsScreen()
        libraryScreen()
        searchScreen()
        watchScreen()
        channelScreen()
        downloadsScreen()
        settingsScreen()
    }
}
