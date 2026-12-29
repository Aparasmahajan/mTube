package com.utube.feature.musichome.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import com.utube.feature.musichome.MusicHomeScreen
import com.utube.feature.musichome.explore.MusicExploreScreen
import com.utube.feature.musichome.explore.MusicShelvesScreen
import com.utube.feature.musichome.samples.SamplesScreen
import com.utube.feature.musichome.search.MusicSearchScreen
import kotlinx.serialization.Serializable

@Serializable
data object MusicHomeRoute

@Serializable
data object MusicSearchRoute

@Serializable
data object MusicExploreRoute

@Serializable
data object MusicSamplesRoute

/** A page of shelves behind a "More" button, a mood or an Explore link. */
@Serializable
data class MusicShelvesRoute(val browseId: String, val params: String? = null, val title: String? = null)

fun NavController.navigateToMusicHome(navOptions: NavOptions? = null) = navigate(MusicHomeRoute, navOptions)

fun NavController.navigateToMusicSearch() = navigate(MusicSearchRoute) { launchSingleTop = true }

fun NavController.navigateToMusicShelves(browseId: String, params: String?, title: String? = null) =
    navigate(MusicShelvesRoute(browseId, params, title))

/** [onSignInExpired]: the user wants to sign in to YouTube again. */
fun NavGraphBuilder.musicHomeScreen(onBack: () -> Unit, onSignInExpired: () -> Unit) {
    composable<MusicHomeRoute> {
        MusicHomeScreen(onSignInExpired = onSignInExpired)
    }
    composable<MusicExploreRoute> { MusicExploreScreen() }
    composable<MusicSamplesRoute> { SamplesScreen() }
    composable<MusicShelvesRoute> { MusicShelvesScreen() }
    composable<MusicSearchRoute> {
        MusicSearchScreen(onBack = onBack)
    }
}
