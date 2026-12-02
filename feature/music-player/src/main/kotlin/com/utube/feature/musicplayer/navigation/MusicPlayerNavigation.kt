package com.utube.feature.musicplayer.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import com.utube.feature.musicplayer.MusicPlayerScreen
import kotlinx.serialization.Serializable

@Serializable
data object MusicPlayerRoute

fun NavController.navigateToMusicPlayer(navOptions: NavOptions? = null) =
    navigate(MusicPlayerRoute, navOptions)

fun NavGraphBuilder.musicPlayerScreen() {
    composable<MusicPlayerRoute> {
        MusicPlayerScreen()
    }
}
