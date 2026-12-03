package com.utube.feature.watch.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import com.utube.feature.watch.WatchScreen
import kotlinx.serialization.Serializable

@Serializable
data class WatchRoute(val videoId: String)

/** Saved-state key of [WatchRoute.videoId]; type-safe navigation names arguments after properties. */
internal const val VIDEO_ID_ARG = "videoId"

fun NavController.navigateToWatch(videoId: String, navOptions: NavOptions? = null) =
    navigate(WatchRoute(videoId), navOptions)

fun NavGraphBuilder.watchScreen(
    onBack: () -> Unit,
    onVideoClick: (String) -> Unit,
    onChannelClick: (String) -> Unit,
) {
    composable<WatchRoute> {
        WatchScreen(onBack = onBack, onVideoClick = onVideoClick, onChannelClick = onChannelClick)
    }
}
