package com.utube.feature.albumsartists

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.utube.core.ui.component.PlaceholderScreen
import com.utube.core.ui.theme.UTubeTheme

@Composable
internal fun MusicLibraryScreen(
    modifier: Modifier = Modifier,
) {
    PlaceholderScreen(
        title = stringResource(R.string.feature_music_library_title),
        description = stringResource(R.string.feature_music_library_description),
        icon = Icons.Outlined.LibraryMusic,
        modifier = modifier,
    )
}

@Preview(showBackground = true)
@Composable
private fun MusicLibraryScreenPreview() {
    UTubeTheme(dynamicColor = false) {
        MusicLibraryScreen()
    }
}
