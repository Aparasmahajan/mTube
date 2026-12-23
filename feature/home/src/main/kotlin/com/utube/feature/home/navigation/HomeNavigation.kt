package com.utube.feature.home.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import com.utube.feature.home.HomeScreen
import kotlinx.serialization.Serializable

@Serializable
data object HomeRoute

fun NavController.navigateToHome(navOptions: NavOptions? = null) =
    navigate(HomeRoute, navOptions)

fun NavGraphBuilder.homeScreen(
    onVideoClick: (String) -> Unit,
    onChannelClick: (String) -> Unit,
    onShortClick: (String) -> Unit,
) {
    composable<HomeRoute> {
        HomeScreen(onVideoClick = onVideoClick, onChannelClick = onChannelClick, onShortClick = onShortClick)
    }
}
