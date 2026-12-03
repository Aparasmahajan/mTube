package com.utube.feature.library.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import com.utube.feature.library.HistoryScreen
import com.utube.feature.library.LibraryScreen
import com.utube.feature.library.PlaylistScreen
import com.utube.feature.library.YoutubePlaylistScreen
import kotlinx.serialization.Serializable

@Serializable
data object LibraryRoute

@Serializable
data object HistoryRoute

@Serializable
data class PlaylistRoute(val playlistId: Long)

@Serializable
data class YoutubePlaylistRoute(val youtubePlaylistId: String)

internal const val PLAYLIST_ID_ARG = "playlistId"
internal const val YOUTUBE_PLAYLIST_ID_ARG = "youtubePlaylistId"

fun NavController.navigateToLibrary(navOptions: NavOptions? = null) = navigate(LibraryRoute, navOptions)

fun NavController.navigateToHistory() = navigate(HistoryRoute)

fun NavController.navigateToPlaylist(playlistId: Long) = navigate(PlaylistRoute(playlistId))

fun NavController.navigateToYoutubePlaylist(playlistId: String) = navigate(YoutubePlaylistRoute(playlistId))

fun NavGraphBuilder.libraryScreen(
    onVideoClick: (String) -> Unit,
    onChannelClick: (String) -> Unit,
    onHistoryClick: () -> Unit,
    onPlaylistClick: (Long) -> Unit,
    onDownloadsClick: () -> Unit,
    onBack: () -> Unit,
) {
    composable<LibraryRoute> {
        LibraryScreen(
            onVideoClick = onVideoClick,
            onHistoryClick = onHistoryClick,
            onPlaylistClick = onPlaylistClick,
            onDownloadsClick = onDownloadsClick,
        )
    }
    composable<HistoryRoute> {
        HistoryScreen(onVideoClick = onVideoClick)
    }
    composable<PlaylistRoute> {
        PlaylistScreen(onVideoClick = onVideoClick, onDeleted = onBack)
    }
    composable<YoutubePlaylistRoute> {
        YoutubePlaylistScreen(onVideoClick = onVideoClick, onChannelClick = onChannelClick)
    }
}
