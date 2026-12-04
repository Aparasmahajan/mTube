package com.utube.music.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import com.utube.feature.musicplayer.navigation.isMusicPlayer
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
        // Quick cross-fades between pages (the default is a slow 700 ms fade); the page under the
        // player stays put while the player slides over it.
        enterTransition = { fadeIn(tween(PAGE_FADE_MS)) },
        exitTransition = { if (targetState.isMusicPlayer()) ExitTransition.KeepUntilTransitionsFinished else fadeOut(tween(PAGE_FADE_MS)) },
        popEnterTransition = { if (initialState.isMusicPlayer()) EnterTransition.None else fadeIn(tween(PAGE_FADE_MS)) },
        popExitTransition = { fadeOut(tween(PAGE_FADE_MS)) },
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

private const val PAGE_FADE_MS = 150
