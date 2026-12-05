package com.utube.video.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.ui.graphics.vector.ImageVector
import com.utube.feature.home.navigation.HomeRoute
import com.utube.feature.library.navigation.LibraryRoute
import com.utube.feature.shorts.navigation.ShortsRoute
import com.utube.feature.subscriptions.navigation.SubscriptionsRoute
import com.utube.video.R

/** Destinations shown in the bottom navigation bar. */
enum class TopLevelDestination(
    val route: Any,
    @StringRes val label: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    HOME(HomeRoute, R.string.nav_home, Icons.Filled.Home, Icons.Outlined.Home),
    SHORTS(ShortsRoute, R.string.nav_shorts, Icons.Filled.Slideshow, Icons.Outlined.Slideshow),
    SUBSCRIPTIONS(
        SubscriptionsRoute,
        R.string.nav_subscriptions,
        Icons.Filled.Subscriptions,
        Icons.Outlined.Subscriptions,
    ),
    LIBRARY(LibraryRoute, R.string.nav_library, Icons.Filled.AccountCircle, Icons.Outlined.AccountCircle),
}
