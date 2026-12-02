package com.utube.feature.channel.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.utube.feature.channel.ChannelScreen
import kotlinx.serialization.Serializable

@Serializable
data class ChannelRoute(val channelId: String)

fun NavController.navigateToChannel(channelId: String, navOptions: NavOptions? = null) =
    navigate(ChannelRoute(channelId), navOptions)

fun NavGraphBuilder.channelScreen() {
    composable<ChannelRoute> { entry ->
        ChannelScreen(channelId = entry.toRoute<ChannelRoute>().channelId)
    }
}
