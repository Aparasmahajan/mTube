package com.utube.feature.settings.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import com.utube.feature.settings.SettingsScreen
import com.utube.feature.settings.signin.YouTubeSignInScreen
import kotlinx.serialization.Serializable

@Serializable
data object SettingsRoute

@Serializable
data object YouTubeSignInRoute

fun NavController.navigateToSettings(navOptions: NavOptions? = null) =
    navigate(SettingsRoute, navOptions)

fun NavController.navigateToYouTubeSignIn() = navigate(YouTubeSignInRoute)

/** [onSignIn] opens [youTubeSignInScreen]; leave it null to hide the YouTube account section. [isMusic]: the music app's settings, where [onEqualizer] opens the equalizer. */
fun NavGraphBuilder.settingsScreen(onSignIn: (() -> Unit)? = null, isMusic: Boolean = false, onEqualizer: (() -> Unit)? = null) {
    composable<SettingsRoute> {
        SettingsScreen(onSignIn = onSignIn, isMusic = isMusic, onEqualizer = onEqualizer)
    }
}

fun NavGraphBuilder.youTubeSignInScreen(onDone: () -> Unit) {
    composable<YouTubeSignInRoute> {
        YouTubeSignInScreen(onDone = onDone)
    }
}
