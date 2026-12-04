package com.utube.music.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import com.utube.feature.albumsartists.navigation.musicLibraryScreen
import com.utube.feature.albumsartists.navigation.navigateToArtist
import com.utube.feature.lyrics.navigation.lyricsScreen
import com.utube.feature.lyrics.navigation.navigateToLyrics
import com.utube.feature.musichome.navigation.MusicHomeRoute
import com.utube.feature.musichome.navigation.musicHomeScreen
import com.utube.feature.musicplayer.navigation.musicPlayerScreen
import com.utube.feature.settings.navigation.settingsScreen

/** Features don't know about each other; cross-feature navigation is wired here and in [MusicApp]. */
@Composable
fun MusicNavHost(
    navController: NavHostController,
    modifier: Modifier = Modifier,
) {
    NavHost(
        navController = navController,
        startDestination = MusicHomeRoute,
        modifier = modifier,
    ) {
        musicHomeScreen(onBack = navController::navigateUp)
        musicLibraryScreen()
        musicPlayerScreen(
            onClose = navController::navigateUp,
            onArtistClick = { id ->
                navController.navigateUp()
                navController.navigateToArtist(id)
            },
            onLyricsClick = { navController.navigateToLyrics() },
        )
        lyricsScreen()
        settingsScreen()
    }
}
