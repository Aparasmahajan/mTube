package com.utube.feature.musicplayer

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.utube.core.ui.component.PlaceholderScreen
import com.utube.core.ui.theme.UTubeTheme

@Composable
internal fun MusicPlayerScreen(
    modifier: Modifier = Modifier,
) {
    PlaceholderScreen(
        title = stringResource(R.string.feature_music_player_title),
        description = stringResource(R.string.feature_music_player_description),
        icon = Icons.Outlined.MusicNote,
        modifier = modifier,
    )
}

@Preview(showBackground = true)
@Composable
private fun MusicPlayerScreenPreview() {
    UTubeTheme(dynamicColor = false) {
        MusicPlayerScreen()
    }
}
