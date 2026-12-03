package com.utube.feature.musichome.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import com.utube.feature.musichome.MusicHomeScreen
import com.utube.feature.musichome.search.MusicSearchScreen
import kotlinx.serialization.Serializable

@Serializable
data object MusicHomeRoute

@Serializable
data object MusicSearchRoute

fun NavController.navigateToMusicHome(navOptions: NavOptions? = null) = navigate(MusicHomeRoute, navOptions)

fun NavController.navigateToMusicSearch() = navigate(MusicSearchRoute) { launchSingleTop = true }

fun NavGraphBuilder.musicHomeScreen(onBack: () -> Unit) {
    composable<MusicHomeRoute> {
        MusicHomeScreen()
    }
    composable<MusicSearchRoute> {
        MusicSearchScreen(onBack = onBack)
    }
}
