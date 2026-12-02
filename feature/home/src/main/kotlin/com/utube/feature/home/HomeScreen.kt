package com.utube.feature.home

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.utube.core.ui.component.PlaceholderScreen
import com.utube.core.ui.theme.UTubeTheme

@Composable
internal fun HomeScreen(
    modifier: Modifier = Modifier,
) {
    PlaceholderScreen(
        title = stringResource(R.string.feature_home_title),
        description = stringResource(R.string.feature_home_description),
        icon = Icons.Outlined.Home,
        modifier = modifier,
    )
}

@Preview(showBackground = true)
@Composable
private fun HomeScreenPreview() {
    UTubeTheme(dynamicColor = false) {
        HomeScreen()
    }
}
