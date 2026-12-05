package com.utube.feature.shorts.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.utube.feature.shorts.ShortsScreen
import kotlinx.serialization.Serializable

@Serializable
data object ShortsRoute

fun NavGraphBuilder.shortsScreen(onChannelClick: (String) -> Unit) {
    composable<ShortsRoute> {
        ShortsScreen(onChannelClick = onChannelClick)
    }
}
