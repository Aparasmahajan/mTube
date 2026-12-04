package com.utube.feature.musicplayer.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.utube.feature.musicplayer.MusicPlayerScreen
import kotlinx.serialization.Serializable

@Serializable
data object MusicPlayerRoute

fun NavController.navigateToMusicPlayer() = navigate(MusicPlayerRoute) { launchSingleTop = true }

fun NavGraphBuilder.musicPlayerScreen(onClose: () -> Unit, onArtistClick: (String) -> Unit, onLyricsClick: () -> Unit) {
    composable<MusicPlayerRoute> {
        MusicPlayerScreen(onClose = onClose, onArtistClick = onArtistClick, onLyricsClick = onLyricsClick)
    }
}
