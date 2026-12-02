package com.utube.feature.library.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import com.utube.feature.library.LibraryScreen
import kotlinx.serialization.Serializable

@Serializable
data object LibraryRoute

fun NavController.navigateToLibrary(navOptions: NavOptions? = null) =
    navigate(LibraryRoute, navOptions)

fun NavGraphBuilder.libraryScreen() {
    composable<LibraryRoute> {
        LibraryScreen()
    }
}
