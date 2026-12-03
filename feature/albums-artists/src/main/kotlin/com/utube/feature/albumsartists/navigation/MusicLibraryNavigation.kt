package com.utube.feature.albumsartists.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import com.utube.feature.albumsartists.AlbumScreen
import com.utube.feature.albumsartists.ArtistScreen
import com.utube.feature.albumsartists.MusicLibraryScreen
import com.utube.feature.albumsartists.MusicPlaylistScreen
import kotlinx.serialization.Serializable

@Serializable
data object MusicLibraryRoute

@Serializable
data class AlbumRoute(val browseId: String)

@Serializable
data class ArtistRoute(val browseId: String)

@Serializable
data class MusicPlaylistRoute(val browseId: String)

/** Argument name shared by the album, artist and playlist routes. */
internal const val BROWSE_ID_ARG = "browseId"

fun NavController.navigateToMusicLibrary(navOptions: NavOptions? = null) = navigate(MusicLibraryRoute, navOptions)

fun NavController.navigateToAlbum(browseId: String) = navigate(AlbumRoute(browseId))

fun NavController.navigateToArtist(browseId: String) = navigate(ArtistRoute(browseId))

fun NavController.navigateToMusicPlaylist(browseId: String) = navigate(MusicPlaylistRoute(browseId))

fun NavGraphBuilder.musicLibraryScreen() {
    composable<MusicLibraryRoute> { MusicLibraryScreen() }
    composable<AlbumRoute> { AlbumScreen() }
    composable<ArtistRoute> { ArtistScreen() }
    composable<MusicPlaylistRoute> { MusicPlaylistScreen() }
}
