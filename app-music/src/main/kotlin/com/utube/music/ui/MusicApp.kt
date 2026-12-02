package com.utube.music.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.utube.feature.lyrics.navigation.LyricsRoute
import com.utube.feature.musicplayer.navigation.MusicPlayerRoute
import com.utube.feature.settings.navigation.SettingsRoute
import com.utube.feature.settings.navigation.navigateToSettings
import com.utube.music.R
import com.utube.music.navigation.MusicNavHost
import com.utube.music.navigation.TopLevelDestination

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicApp(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    val topLevel = TopLevelDestination.entries.firstOrNull { destination.isInHierarchy(it.route) }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(destination.titleRes())) },
                navigationIcon = {
                    if (topLevel == null) {
                        IconButton(onClick = navController::navigateUp) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back))
                        }
                    }
                },
                actions = {
                    if (topLevel != null) {
                        IconButton(onClick = { navController.navigateToSettings() }) {
                            Icon(Icons.Outlined.Settings, stringResource(R.string.action_settings))
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (topLevel != null) {
                NavigationBar {
                    TopLevelDestination.entries.forEach { item ->
                        val selected = item == topLevel
                        NavigationBarItem(
                            selected = selected,
                            onClick = { navController.navigateToTopLevel(item) },
                            icon = {
                                Icon(if (selected) item.selectedIcon else item.unselectedIcon, contentDescription = null)
                            },
                            label = { Text(stringResource(item.label)) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        MusicNavHost(
            navController = navController,
            modifier = Modifier.padding(padding),
        )
    }
}

private fun NavDestination?.isInHierarchy(route: Any): Boolean =
    this?.hierarchy?.any { it.hasRoute(route::class) } == true

private fun NavDestination?.titleRes(): Int = when {
    isInHierarchy(MusicPlayerRoute) -> R.string.title_now_playing
    isInHierarchy(LyricsRoute) -> R.string.title_lyrics
    isInHierarchy(SettingsRoute) -> R.string.title_settings
    else -> TopLevelDestination.entries.firstOrNull { isInHierarchy(it.route) }?.label ?: R.string.app_name
}

/** Switch tabs, keeping one copy of each tab's back stack and restoring its state. */
private fun NavHostController.navigateToTopLevel(destination: TopLevelDestination) {
    navigate(destination.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
