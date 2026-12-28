package com.utube.video.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.utube.core.ui.component.AppLogo
import com.utube.feature.channel.navigation.ChannelRoute
import com.utube.core.ui.component.LocalPlayerInUse
import com.utube.core.ui.component.LocalTabReselected
import com.utube.feature.channel.navigation.navigateToChannel
import com.utube.feature.downloads.navigation.DownloadsRoute
import com.utube.feature.library.LibraryActionsHost
import com.utube.feature.library.navigation.HistoryRoute
import com.utube.feature.library.navigation.PlaylistRoute
import com.utube.feature.library.navigation.YoutubePlaylistRoute
import com.utube.feature.library.navigation.navigateToYoutubePlaylist
import com.utube.feature.search.navigation.SearchRoute
import com.utube.feature.search.navigation.navigateToSearch
import com.utube.feature.settings.navigation.SettingsRoute
import com.utube.feature.settings.navigation.YouTubeSignInRoute
import com.utube.feature.shorts.navigation.ShortsPlayerRoute
import com.utube.feature.shorts.navigation.ShortsRoute
import com.utube.feature.shorts.navigation.navigateToShort
import com.utube.feature.settings.navigation.navigateToSettings
import com.utube.feature.watch.sheet.PlayerSheet
import com.utube.feature.watch.sheet.PlayerSheetViewModel
import com.utube.video.LinkTarget
import com.utube.video.R
import com.utube.video.navigation.TopLevelDestination
import com.utube.video.navigation.VideoNavHost
import kotlin.reflect.KClass
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoApp(
    modifier: Modifier = Modifier,
    link: LinkTarget? = null,
    onLinkOpened: () -> Unit = {},
    navController: NavHostController = rememberNavController(),
    // The activity's own, not a page's: the player outlives every page.
    player: PlayerSheetViewModel = hiltViewModel(),
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    val topLevel = TopLevelDestination.entries.firstOrNull { destination.isInHierarchy(it.route) }
    // Shorts fill the screen and have players of their own, so no video floats over them.
    val onShorts = destination.isInHierarchy(ShortsRoute) || destination.isInHierarchy(ShortsPlayerRoute::class)
    val playerState by player.state.collectAsStateWithLifecycle()
    // The tab to show highlighted while the bottom bar slides away.
    var lastTopLevel by remember { mutableStateOf(TopLevelDestination.entries.first()) }
    LaunchedEffect(topLevel) { topLevel?.let { lastTopLevel = it } }
    // Search and Shorts draw their own top area.
    val ownsTopBar = destination.isInHierarchy(SearchRoute) || onShorts

    // The top bar slides away while scrolling down and comes back on any scroll up.
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    LaunchedEffect(destination?.id) { scrollBehavior.state.heightOffset = 0f }

    LaunchedEffect(link) {
        if (link == null) return@LaunchedEffect
        // On a cold start the link is here before the navigation graph is.
        navController.currentBackStackEntryFlow.first()
        when (link) {
            is LinkTarget.Video -> player.open(link.id)
            is LinkTarget.Short -> {
                player.minimize()
                navController.navigateToShort(link.id)
            }
            is LinkTarget.Channel -> {
                player.minimize()
                navController.navigateToChannel(link.id)
            }
            is LinkTarget.Playlist -> {
                player.minimize()
                navController.navigateToYoutubePlaylist(link.id)
            }
        }
        onLinkOpened()
    }

    val reselected = remember { MutableSharedFlow<Unit>(extraBufferCapacity = 1) }
    LaunchedEffect(reselected) { reselected.collect { scrollBehavior.state.heightOffset = 0f } }

    // Around the player too: its page has video menus and the save sheet.
    LibraryActionsHost(
        onVideoClick = player::open,
        onChannelClick = {
            player.minimize()
            navController.navigateToChannel(it)
        },
        content = { Box(modifier) {
        Scaffold(
            modifier = Modifier
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                // Covered by the open player, so not there for screen readers either.
                .then(if (playerState.expanded) Modifier.clearAndSetSemantics {} else Modifier),
            topBar = {
                if (!ownsTopBar) {
                    TopAppBar(
                        title = {
                            if (topLevel == TopLevelDestination.HOME) {
                                AppLogo(stringResource(R.string.app_name))
                            } else {
                                Text(stringResource(destination.titleRes()))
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
                                IconButton(onClick = { navController.navigateToSearch() }) {
                                    Icon(Icons.Outlined.Search, stringResource(R.string.action_search))
                                }
                                IconButton(onClick = { navController.navigateToSettings() }) {
                                    Icon(Icons.Outlined.Settings, stringResource(R.string.action_settings))
                                }
                            }
                        },
                        scrollBehavior = if (topLevel != null) scrollBehavior else null,
                        colors = TopAppBarDefaults.topAppBarColors(scrolledContainerColor = MaterialTheme.colorScheme.background),
                    )
                }
            },
            bottomBar = {
                AnimatedVisibility(
                    visible = topLevel != null,
                    enter = expandVertically(),
                    exit = shrinkVertically(),
                ) {
                    BottomBar(
                        selected = topLevel ?: lastTopLevel,
                        onSelect = { tab -> if (tab == topLevel) reselected.tryEmit(Unit) else navController.navigateToTopLevel(tab) },
                    )
                }
            },
        ) { padding ->
            CompositionLocalProvider(LocalTabReselected provides reselected, LocalPlayerInUse provides (playerState.sheet != null)) {
                VideoNavHost(
                    navController = navController,
                    onVideoClick = player::open,
                    // Shorts reach up under the status bar.
                    modifier = Modifier.padding(if (onShorts) PaddingValues(bottom = padding.calculateBottomPadding()) else padding),
                )
            }
        }
        val navigationBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val bottomBar by animateDpAsState(navigationBar + if (topLevel != null) BOTTOM_BAR_HEIGHT else 0.dp, label = "bottomBar")
        PlayerSheet(
            controller = player,
            hidden = onShorts && !playerState.expanded,
            bottomBar = bottomBar,
            onChannelClick = { navController.navigateToChannel(it) },
            onShortClick = {
                player.minimize()
                navController.navigateToShort(it)
            },
        )
    } })
}

private val BOTTOM_BAR_HEIGHT = 52.dp

/** Compact bottom bar: small icons and labels, filled icon for the current tab, no indicator pill. */
@Composable
private fun BottomBar(
    selected: TopLevelDestination,
    onSelect: (TopLevelDestination) -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)
            Row(
                Modifier
                    .navigationBarsPadding()
                    .fillMaxWidth()
                    .height(BOTTOM_BAR_HEIGHT),
            ) {
                TopLevelDestination.entries.forEach { item ->
                    val isSelected = item == selected
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .selectable(selected = isSelected, role = Role.Tab, onClick = { onSelect(item) }),
                    ) {
                        Icon(if (isSelected) item.selectedIcon else item.unselectedIcon, contentDescription = null)
                        Text(
                            text = stringResource(item.label),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        )
                    }
                }
            }
        }
    }
}

private fun NavDestination?.isInHierarchy(route: Any): Boolean = isInHierarchy(route::class)

private fun NavDestination?.isInHierarchy(route: KClass<*>): Boolean =
    this?.hierarchy?.any { it.hasRoute(route) } == true

private fun NavDestination?.titleRes(): Int = when {
    isInHierarchy(SearchRoute) -> R.string.title_search
    isInHierarchy(DownloadsRoute) -> R.string.title_downloads
    isInHierarchy(SettingsRoute) -> R.string.title_settings
    isInHierarchy(YouTubeSignInRoute) -> R.string.title_youtube_sign_in
    isInHierarchy(HistoryRoute::class) -> R.string.title_history
    // Channel and playlist pages carry their name in the header, like YouTube.
    isInHierarchy(ChannelRoute::class) || isInHierarchy(PlaylistRoute::class) ||
        isInHierarchy(YoutubePlaylistRoute::class) -> R.string.title_blank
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
