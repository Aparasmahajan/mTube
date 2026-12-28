package com.utube.feature.shorts.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.utube.feature.shorts.ShortsScreen
import kotlinx.serialization.Serializable

@Serializable
data object ShortsRoute

/** The Shorts feed starting with one Short, from a shelf or a link. */
@Serializable
data class ShortsPlayerRoute(val videoId: String)

fun NavController.navigateToShort(videoId: String) = navigate(ShortsPlayerRoute(videoId))

fun NavGraphBuilder.shortsScreen(onBack: () -> Unit, onChannelClick: (String) -> Unit, onVideoClick: (String) -> Unit) {
    composable<ShortsRoute> { ShortsScreen(onChannelClick, onVideoClick, onBack = null) }
    composable<ShortsPlayerRoute> { ShortsScreen(onChannelClick, onVideoClick, onBack = onBack) }
}
