package com.utube.feature.musichome.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import com.utube.feature.musichome.MusicHomeScreen
import kotlinx.serialization.Serializable

@Serializable
data object MusicHomeRoute

fun NavController.navigateToMusicHome(navOptions: NavOptions? = null) =
    navigate(MusicHomeRoute, navOptions)

fun NavGraphBuilder.musicHomeScreen() {
    composable<MusicHomeRoute> {
        MusicHomeScreen()
    }
}
