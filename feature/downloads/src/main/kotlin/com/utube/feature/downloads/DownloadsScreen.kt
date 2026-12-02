package com.utube.feature.downloads

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.utube.core.ui.component.PlaceholderScreen
import com.utube.core.ui.theme.UTubeTheme

@Composable
internal fun DownloadsScreen(
    modifier: Modifier = Modifier,
) {
    PlaceholderScreen(
        title = stringResource(R.string.feature_downloads_title),
        description = stringResource(R.string.feature_downloads_description),
        icon = Icons.Outlined.Download,
        modifier = modifier,
    )
}

@Preview(showBackground = true)
@Composable
private fun DownloadsScreenPreview() {
    UTubeTheme(dynamicColor = false) {
        DownloadsScreen()
    }
}
