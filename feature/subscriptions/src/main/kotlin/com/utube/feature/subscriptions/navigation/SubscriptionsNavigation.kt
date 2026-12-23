package com.utube.feature.subscriptions.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import com.utube.feature.subscriptions.SubscriptionsScreen
import kotlinx.serialization.Serializable

@Serializable
data object SubscriptionsRoute

fun NavController.navigateToSubscriptions(navOptions: NavOptions? = null) =
    navigate(SubscriptionsRoute, navOptions)

fun NavGraphBuilder.subscriptionsScreen(
    onVideoClick: (String) -> Unit,
    onShortClick: (String) -> Unit,
    onChannelClick: (String) -> Unit,
    onImport: () -> Unit,
) {
    composable<SubscriptionsRoute> {
        SubscriptionsScreen(onVideoClick = onVideoClick, onShortClick = onShortClick, onChannelClick = onChannelClick, onImport = onImport)
    }
}
