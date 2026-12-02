package com.utube.music.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import com.utube.feature.albumsartists.navigation.musicLibraryScreen
import com.utube.feature.lyrics.navigation.lyricsScreen
import com.utube.feature.musichome.navigation.MusicHomeRoute
import com.utube.feature.musichome.navigation.musicHomeScreen
import com.utube.feature.musicplayer.navigation.musicPlayerScreen
import com.utube.feature.settings.navigation.settingsScreen

@Composable
fun MusicNavHost(
    navController: NavHostController,
    modifier: Modifier = Modifier,
) {
    NavHost(
        navController = navController,
        startDestination = MusicHomeRoute,
        modifier = modifier,
    ) {
        musicHomeScreen()
        musicLibraryScreen()
        musicPlayerScreen()
        lyricsScreen()
        settingsScreen()
    }
}
