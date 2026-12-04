package com.utube.feature.musicplayer.navigation

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.utube.feature.musicplayer.MusicPlayerScreen
import kotlinx.serialization.Serializable

@Serializable
data object MusicPlayerRoute

fun NavController.navigateToMusicPlayer() = navigate(MusicPlayerRoute) { launchSingleTop = true }

/** Whether this entry is the player; the page under it should stay put while it slides in. */
fun NavBackStackEntry.isMusicPlayer(): Boolean = destination.hasRoute<MusicPlayerRoute>()

fun NavGraphBuilder.musicPlayerScreen(onClose: () -> Unit, onArtistClick: (String) -> Unit, onLyricsClick: () -> Unit) {
    composable<MusicPlayerRoute>(
        // As in YouTube Music: the player slides up from the mini player and back down to close.
        enterTransition = { slideInVertically(tween(OPEN_MS, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(OPEN_MS / 2)) },
        exitTransition = { fadeOut(tween(FADE_MS)) },
        popEnterTransition = { fadeIn(tween(FADE_MS)) },
        popExitTransition = { slideOutVertically(tween(OPEN_MS, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(OPEN_MS)) },
    ) {
        MusicPlayerScreen(onClose = onClose, onArtistClick = onArtistClick, onLyricsClick = onLyricsClick)
    }
}

private const val OPEN_MS = 300
private const val FADE_MS = 150
