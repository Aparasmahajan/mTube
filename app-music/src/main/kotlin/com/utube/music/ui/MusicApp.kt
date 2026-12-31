package com.utube.music.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.utube.core.extractor.music.BrowseTarget
import com.utube.core.extractor.music.PODCAST_ID_PREFIX
import com.utube.core.ui.component.AppLogo
import com.utube.core.ui.music.LocalMusicNavigator
import com.utube.core.ui.music.MusicNavigator
import com.utube.feature.albumsartists.navigation.MusicImportRoute
import com.utube.feature.albumsartists.navigation.navigateToAlbum
import com.utube.feature.albumsartists.navigation.navigateToArtist
import com.utube.feature.albumsartists.navigation.navigateToMusicPlaylist
import com.utube.feature.lyrics.navigation.LyricsPane
import com.utube.feature.musichome.navigation.MusicSearchRoute
import com.utube.feature.musichome.navigation.navigateToMusicSearch
import com.utube.feature.musichome.navigation.navigateToMusicShelves
import com.utube.feature.musicplayer.MINI_PLAYER_HEIGHT
import com.utube.feature.musicplayer.MusicActionsHost
import com.utube.feature.musicplayer.MusicPlayerSheet
import com.utube.feature.musicplayer.MusicPlayerViewModel
import com.utube.feature.musicplayer.rememberMusicPlayerSheetState
import com.utube.feature.settings.navigation.SettingsRoute
import com.utube.feature.settings.navigation.YouTubeSignInRoute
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
    playerViewModel: MusicPlayerViewModel = hiltViewModel(),
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    val topLevel = TopLevelDestination.entries.firstOrNull { destination.isInHierarchy(it.route::class) }
    // Samples reach under the status bar.
    val isSamples = topLevel == TopLevelDestination.SAMPLES
    val ownsTopBar = isSamples || destination.isInHierarchy(MusicSearchRoute::class)

    val sheet = rememberMusicPlayerSheetState()
    val density = LocalDensity.current
    var navigationHeight by remember { mutableIntStateOf(0) }
    val systemSpace = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomSpace by animateDpAsState(if (topLevel != null) with(density) { navigationHeight.toDp() } else systemSpace, label = "under the player")
    val playerState by playerViewModel.state.collectAsStateWithLifecycle()

    val navigator = remember(navController) {
        object : MusicNavigator {
            // An episode names its show where a song names its album.
            override fun openAlbum(browseId: String) = if (browseId.startsWith(PODCAST_ID_PREFIX)) openPlaylist(browseId) else navController.navigateToAlbum(browseId)
            override fun openArtist(browseId: String) = navController.navigateToArtist(browseId)
            override fun openPlaylist(browseId: String) = navController.navigateToMusicPlaylist(browseId)
            override fun openMore(target: BrowseTarget) = when {
                target.browseId.startsWith("VL") || target.browseId.startsWith(PODCAST_ID_PREFIX) -> openPlaylist(target.browseId)
                else -> navController.navigateToMusicShelves(target.browseId, target.params)
            }
        }
    }

    CompositionLocalProvider(LocalMusicNavigator provides navigator) {
        MusicActionsHost(viewModel = playerViewModel, content = {
            Box(modifier.fillMaxSize()) {
                Scaffold(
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
                        if (topLevel != null) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.background,
                                // Makes way as the player opens, and comes back as it shrinks.
                                modifier = Modifier
                                    .onSizeChanged { navigationHeight = it.height }
                                    .graphicsLayer { translationY = sheet.fraction * size.height },
                            ) {
                                TopLevelDestination.entries.forEach { item ->
                                    val selected = item == topLevel
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navController.navigateToTopLevel(item) },
                                        icon = { Icon(if (selected) item.selectedIcon else item.unselectedIcon, contentDescription = null) },
                                        label = { Text(stringResource(item.label)) },
                                    )
                                }
                            }
                        }
                    },
                ) { padding ->
                    MusicNavHost(
                        navController = navController,
                        modifier = Modifier
                            .padding(if (isSamples) PaddingValues(bottom = padding.calculateBottomPadding()) else padding)
                            // The search page looks after the status bar itself, and would leave its space twice.
                            .consumeWindowInsets(if (isSamples) PaddingValues(0.dp) else padding)
                            .padding(bottom = if (playerState.current != null) MINI_PLAYER_HEIGHT else 0.dp),
                    )
                }
                MusicPlayerSheet(
                    sheet = sheet,
                    bottomSpace = bottomSpace,
                    onArtistClick = navigator::openArtist,
                    onAlbumClick = navigator::openAlbum,
                    lyrics = { LyricsPane() },
                    viewModel = playerViewModel,
                )
            }
        })
    }
}

private fun NavDestination?.isInHierarchy(route: KClass<*>): Boolean =
    this?.hierarchy?.any { it.hasRoute(route) } == true

private fun NavDestination?.titleRes(): Int = when {
    isInHierarchy(SettingsRoute::class) -> R.string.title_settings
    isInHierarchy(YouTubeSignInRoute::class) -> R.string.title_youtube_sign_in
    isInHierarchy(MusicImportRoute::class) -> R.string.title_import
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
