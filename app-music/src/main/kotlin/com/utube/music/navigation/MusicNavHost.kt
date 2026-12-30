package com.utube.music.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import com.utube.feature.albumsartists.navigation.musicLibraryScreen
import com.utube.feature.musichome.navigation.MusicHomeRoute
import com.utube.feature.musichome.navigation.musicHomeScreen
import com.utube.feature.musicplayer.MusicEqualizerSheet
import com.utube.feature.settings.navigation.navigateToSettings
import com.utube.feature.settings.navigation.navigateToYouTubeSignIn
import com.utube.feature.settings.navigation.settingsScreen
import com.utube.feature.settings.navigation.youTubeSignInScreen

/** Features don't know about each other; cross-feature navigation is wired in [com.utube.music.ui.MusicApp]. */
@Composable
fun MusicNavHost(
    navController: NavHostController,
    modifier: Modifier = Modifier,
) {
    var showEqualizer by rememberSaveable { mutableStateOf(false) }
    if (showEqualizer) MusicEqualizerSheet(onDismiss = { showEqualizer = false })
    NavHost(
        navController = navController,
        startDestination = MusicHomeRoute,
        modifier = modifier,
        // Quick cross-fades between pages (the default is a slow 700 ms fade).
        enterTransition = { fadeIn(tween(PAGE_FADE_MS)) },
        exitTransition = { fadeOut(tween(PAGE_FADE_MS)) },
        popEnterTransition = { fadeIn(tween(PAGE_FADE_MS)) },
        popExitTransition = { fadeOut(tween(PAGE_FADE_MS)) },
    ) {
        musicHomeScreen(onBack = navController::navigateUp, onSignInExpired = { navController.navigateToSettings() })
        musicLibraryScreen(navController)
        settingsScreen(onSignIn = { navController.navigateToYouTubeSignIn() }, isMusic = true, onEqualizer = { showEqualizer = true })
        youTubeSignInScreen(onDone = navController::navigateUp)
    }
}

private const val PAGE_FADE_MS = 150
