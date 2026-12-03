package com.utube.music.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.utube.core.ui.component.AppLogo
import com.utube.core.ui.music.LocalMusicNavigator
import com.utube.core.ui.music.MusicNavigator
import com.utube.feature.albumsartists.navigation.navigateToAlbum
import com.utube.feature.albumsartists.navigation.navigateToArtist
import com.utube.feature.albumsartists.navigation.navigateToMusicPlaylist
import com.utube.feature.lyrics.navigation.LyricsRoute
import com.utube.feature.musichome.navigation.MusicSearchRoute
import com.utube.feature.musichome.navigation.navigateToMusicSearch
import com.utube.feature.musicplayer.MiniMusicPlayer
import com.utube.feature.musicplayer.MusicActionsHost
import com.utube.feature.musicplayer.navigation.MusicPlayerRoute
import com.utube.feature.musicplayer.navigation.navigateToMusicPlayer
import com.utube.feature.settings.navigation.SettingsRoute
import com.utube.feature.settings.navigation.navigateToSettings
import com.utube.music.R
import com.utube.music.navigation.MusicNavHost
import com.utube.music.navigation.TopLevelDestination
import kotlin.reflect.KClass

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicApp(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    val topLevel = TopLevelDestination.entries.firstOrNull { destination.isInHierarchy(it.route::class) }
    // Search and the player draw their own top area; the player covers the whole screen.
    val isPlayer = destination.isInHierarchy(MusicPlayerRoute::class)
    val ownsTopBar = isPlayer || destination.isInHierarchy(MusicSearchRoute::class)

    val navigator = remember(navController) {
        object : MusicNavigator {
            override fun openAlbum(browseId: String) = navController.navigateToAlbum(browseId)
            override fun openArtist(browseId: String) = navController.navigateToArtist(browseId)
            override fun openPlaylist(browseId: String) = navController.navigateToMusicPlaylist(browseId)
        }
    }

    CompositionLocalProvider(LocalMusicNavigator provides navigator) {
        MusicActionsHost(content = {
            Scaffold(
                modifier = modifier,
                topBar = {
                    if (!ownsTopBar) {
                        TopAppBar(
                            title = {
                                when (topLevel) {
                                    TopLevelDestination.HOME -> AppLogo(stringResource(R.string.app_name))
                                    null -> Text(stringResource(destination.titleRes()))
                                    else -> Text(stringResource(topLevel.label))
                                }
                            },
                            navigationIcon = {
                                if (topLevel == null) {
                                    IconButton(onClick = navController::navigateUp) {
                                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back))
                                    }
                                }
                            },
                            actions = {
                                if (topLevel != null) {
                                    IconButton(onClick = { navController.navigateToMusicSearch() }) {
                                        Icon(Icons.Outlined.Search, stringResource(R.string.action_search))
                                    }
                                    IconButton(onClick = { navController.navigateToSettings() }) {
                                        Icon(Icons.Outlined.Settings, stringResource(R.string.action_settings))
                                    }
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                        )
                    }
                },
                bottomBar = {
                    if (!isPlayer) {
                        Column {
                            MiniMusicPlayer(
                                onOpen = { navController.navigateToMusicPlayer() },
                                modifier = if (topLevel == null) Modifier.navigationBarsPadding() else Modifier,
                            )
                            if (topLevel != null) {
                                NavigationBar(containerColor = MaterialTheme.colorScheme.background) {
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
                        }
                    }
                },
            ) { padding ->
                MusicNavHost(
                    navController = navController,
                    modifier = if (isPlayer) Modifier else Modifier.padding(padding),
                )
            }
        })
    }
}

private fun NavDestination?.isInHierarchy(route: KClass<*>): Boolean =
    this?.hierarchy?.any { it.hasRoute(route) } == true

private fun NavDestination?.titleRes(): Int = when {
    isInHierarchy(LyricsRoute::class) -> R.string.title_lyrics
    isInHierarchy(SettingsRoute::class) -> R.string.title_settings
    // Album, artist and playlist pages carry their name in the header.
    else -> R.string.title_blank
}

/** Switch tabs, keeping one copy of each tab's back stack and restoring its state. */
private fun NavHostController.navigateToTopLevel(destination: TopLevelDestination) {
    navigate(destination.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
