package com.utube.feature.library

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.utube.core.ui.component.PlaceholderScreen
import com.utube.core.ui.theme.UTubeTheme

@Composable
internal fun LibraryScreen(
    modifier: Modifier = Modifier,
) {
    PlaceholderScreen(
        title = stringResource(R.string.feature_library_title),
        description = stringResource(R.string.feature_library_description),
        icon = Icons.Outlined.VideoLibrary,
        modifier = modifier,
    )
}

@Preview(showBackground = true)
@Composable
private fun LibraryScreenPreview() {
    UTubeTheme(dynamicColor = false) {
        LibraryScreen()
    }
}
