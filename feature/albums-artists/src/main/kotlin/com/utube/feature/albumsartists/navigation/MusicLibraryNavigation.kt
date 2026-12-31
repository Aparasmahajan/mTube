package com.utube.feature.albumsartists.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import com.utube.feature.albumsartists.AlbumScreen
import com.utube.feature.albumsartists.ArtistScreen
import com.utube.feature.albumsartists.ImportScreen
import com.utube.feature.albumsartists.MusicDownloadsScreen
import com.utube.feature.albumsartists.MusicLibraryScreen
import com.utube.feature.albumsartists.MusicPlaylistScreen
import com.utube.feature.albumsartists.SongListId
import com.utube.feature.albumsartists.SongListScreen
import kotlinx.serialization.Serializable

@Serializable
data object MusicLibraryRoute

/** Liked songs, history, or one of the phone's playlists: see [SongListId]. */
@Serializable
data class SongListRoute(val listId: Long)

@Serializable
data object MusicDownloadsRoute

@Serializable
data object MusicImportRoute

@Serializable
data class AlbumRoute(val browseId: String)

@Serializable
data class ArtistRoute(val browseId: String)

@Serializable
data class MusicPlaylistRoute(val browseId: String)

/** Argument name shared by the album, artist and playlist routes. */
internal const val BROWSE_ID_ARG = "browseId"
internal const val LIST_ID_ARG = "listId"

fun NavController.navigateToMusicLibrary(navOptions: NavOptions? = null) = navigate(MusicLibraryRoute, navOptions)

fun NavController.navigateToAlbum(browseId: String) = navigate(AlbumRoute(browseId))

fun NavController.navigateToArtist(browseId: String) = navigate(ArtistRoute(browseId))

fun NavController.navigateToMusicPlaylist(browseId: String) = navigate(MusicPlaylistRoute(browseId))

fun NavGraphBuilder.musicLibraryScreen(navController: NavController) {
    composable<MusicLibraryRoute> {
        MusicLibraryScreen(
            onSongList = { navController.navigate(SongListRoute(it)) },
            onDownloads = { navController.navigate(MusicDownloadsRoute) },
            onImport = { navController.navigate(MusicImportRoute) },
        )
    }
    composable<SongListRoute> { SongListScreen(onDeleted = navController::navigateUp) }
    composable<MusicImportRoute> { ImportScreen(onSongList = { navController.navigate(SongListRoute(it)) }) }
    composable<MusicDownloadsRoute> { MusicDownloadsScreen() }
    composable<AlbumRoute> { AlbumScreen() }
    composable<ArtistRoute> { ArtistScreen() }
    composable<MusicPlaylistRoute> { MusicPlaylistScreen() }
}
