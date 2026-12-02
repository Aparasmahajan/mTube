package com.utube.feature.lyrics

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.utube.core.ui.component.PlaceholderScreen
import com.utube.core.ui.theme.UTubeTheme

@Composable
internal fun LyricsScreen(
    modifier: Modifier = Modifier,
) {
    PlaceholderScreen(
        title = stringResource(R.string.feature_lyrics_title),
        description = stringResource(R.string.feature_lyrics_description),
        icon = Icons.Outlined.Mic,
        modifier = modifier,
    )
}

@Preview(showBackground = true)
@Composable
private fun LyricsScreenPreview() {
    UTubeTheme(dynamicColor = false) {
        LyricsScreen()
    }
}
