package com.utube.feature.albumsartists.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import com.utube.feature.albumsartists.MusicLibraryScreen
import kotlinx.serialization.Serializable

@Serializable
data object MusicLibraryRoute

fun NavController.navigateToMusicLibrary(navOptions: NavOptions? = null) =
    navigate(MusicLibraryRoute, navOptions)

fun NavGraphBuilder.musicLibraryScreen() {
    composable<MusicLibraryRoute> {
        MusicLibraryScreen()
    }
}
