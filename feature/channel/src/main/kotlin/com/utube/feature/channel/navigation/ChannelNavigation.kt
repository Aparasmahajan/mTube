package com.utube.feature.channel.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import com.utube.feature.channel.ChannelScreen
import kotlinx.serialization.Serializable

@Serializable
data class ChannelRoute(val channelId: String)

/** Saved-state key of [ChannelRoute.channelId]. */
internal const val CHANNEL_ID_ARG = "channelId"

fun NavController.navigateToChannel(channelId: String, navOptions: NavOptions? = null) =
    navigate(ChannelRoute(channelId), navOptions)

fun NavGraphBuilder.channelScreen(onVideoClick: (String) -> Unit) {
    composable<ChannelRoute> {
        ChannelScreen(onVideoClick = onVideoClick)
    }
}
