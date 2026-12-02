package com.utube.feature.watch

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.utube.core.ui.component.PlaceholderScreen
import com.utube.core.ui.theme.UTubeTheme

@Composable
internal fun WatchScreen(
    videoId: String,
    modifier: Modifier = Modifier,
) {
    PlaceholderScreen(
        title = stringResource(R.string.feature_watch_title),
        description = stringResource(R.string.feature_watch_description, videoId),
        icon = Icons.Outlined.PlayCircle,
        modifier = modifier,
    )
}

@Preview(showBackground = true)
@Composable
private fun WatchScreenPreview() {
    UTubeTheme(dynamicColor = false) {
        WatchScreen(videoId = "dQw4w9WgXcQ")
    }
}
