package com.utube.feature.lyrics.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import com.utube.feature.lyrics.LyricsScreen
import kotlinx.serialization.Serializable

@Serializable
data object LyricsRoute

fun NavController.navigateToLyrics(navOptions: NavOptions? = null) =
    navigate(LyricsRoute, navOptions)

fun NavGraphBuilder.lyricsScreen() {
    composable<LyricsRoute> {
        LyricsScreen()
    }
}
