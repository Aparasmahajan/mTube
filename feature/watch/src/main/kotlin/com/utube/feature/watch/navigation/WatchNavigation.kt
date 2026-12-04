package com.utube.feature.watch.navigation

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
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.utube.feature.watch.WatchScreen
import kotlinx.serialization.Serializable

@Serializable
data class WatchRoute(val videoId: String)

/** Saved-state key of [WatchRoute.videoId]; type-safe navigation names arguments after properties. */
internal const val VIDEO_ID_ARG = "videoId"

/**
 * Opens the watch page. As on YouTube there's one player: a video opened from the watch page
 * replaces it rather than stacking, so minimizing (or back) returns to where the user came from,
 * never to an earlier video.
 */
fun NavController.navigateToWatch(videoId: String) {
    val top = currentBackStackEntry
    if (top != null && top.isWatch()) {
        if (top.toRoute<WatchRoute>().videoId == videoId) return
        navigate(WatchRoute(videoId)) { popUpTo(top.destination.id) { inclusive = true } }
    } else {
        navigate(WatchRoute(videoId)) { launchSingleTop = true }
    }
}

/** Leaves the watch page, if it's on top: the video carries on in the mini player. */
fun NavHostController.minimizeWatch() {
    if (currentBackStackEntry?.isWatch() == true) popBackStack()
}

/** Whether this entry is the watch page; the page under it should stay put while it slides in. */
fun NavBackStackEntry.isWatch(): Boolean = destination.hasRoute<WatchRoute>()

fun NavGraphBuilder.watchScreen(
    onBack: () -> Unit,
    onVideoClick: (String) -> Unit,
    onChannelClick: (String) -> Unit,
) {
    composable<WatchRoute>(
        // The player slides up over the page it was opened from and back down when minimized, as
        // on YouTube. Swapping one video for another just cross-fades.
        enterTransition = {
            if (initialState.isWatch()) {
                fadeIn(tween(SWAP_MS))
            } else {
                slideInVertically(tween(OPEN_MS, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(OPEN_MS / 2))
            }
        },
        exitTransition = { fadeOut(tween(SWAP_MS)) },
        popEnterTransition = { fadeIn(tween(SWAP_MS)) },
        popExitTransition = {
            slideOutVertically(tween(OPEN_MS, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(OPEN_MS))
        },
    ) {
        WatchScreen(onBack = onBack, onVideoClick = onVideoClick, onChannelClick = onChannelClick)
    }
}

private const val OPEN_MS = 300
private const val SWAP_MS = 150
