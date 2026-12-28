package com.utube.music.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.SmartDisplay
import androidx.compose.ui.graphics.vector.ImageVector
import com.utube.feature.albumsartists.navigation.MusicLibraryRoute
import com.utube.feature.musichome.navigation.MusicExploreRoute
import com.utube.feature.musichome.navigation.MusicHomeRoute
import com.utube.feature.musichome.navigation.MusicSamplesRoute
import com.utube.music.R

/** Destinations shown in the bottom navigation bar. */
enum class TopLevelDestination(
    val route: Any,
    @StringRes val label: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    HOME(MusicHomeRoute, R.string.nav_home, Icons.Filled.Home, Icons.Outlined.Home),
    SAMPLES(MusicSamplesRoute, R.string.nav_samples, Icons.Filled.SmartDisplay, Icons.Outlined.SmartDisplay),
    EXPLORE(MusicExploreRoute, R.string.nav_explore, Icons.Filled.Explore, Icons.Outlined.Explore),
    LIBRARY(MusicLibraryRoute, R.string.nav_library, Icons.Filled.LibraryMusic, Icons.Outlined.LibraryMusic),
}
