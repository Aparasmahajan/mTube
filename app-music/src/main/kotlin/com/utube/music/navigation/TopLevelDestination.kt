package com.utube.music.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.ui.graphics.vector.ImageVector
import com.utube.feature.albumsartists.navigation.MusicLibraryRoute
import com.utube.feature.musichome.navigation.MusicHomeRoute
import com.utube.music.R

/** Destinations shown in the bottom navigation bar. */
enum class TopLevelDestination(
    val route: Any,
    @StringRes val label: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    HOME(MusicHomeRoute, R.string.nav_home, Icons.Filled.Home, Icons.Outlined.Home),
    LIBRARY(MusicLibraryRoute, R.string.nav_library, Icons.Filled.LibraryMusic, Icons.Outlined.LibraryMusic),
}
