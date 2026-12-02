package com.utube.feature.watch.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.utube.feature.watch.WatchScreen
import kotlinx.serialization.Serializable

@Serializable
data class WatchRoute(val videoId: String)

fun NavController.navigateToWatch(videoId: String, navOptions: NavOptions? = null) =
    navigate(WatchRoute(videoId), navOptions)

fun NavGraphBuilder.watchScreen() {
    composable<WatchRoute> { entry ->
        WatchScreen(videoId = entry.toRoute<WatchRoute>().videoId)
    }
}
