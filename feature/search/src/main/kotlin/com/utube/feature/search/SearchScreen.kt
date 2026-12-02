package com.utube.feature.search

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.utube.core.ui.component.PlaceholderScreen
import com.utube.core.ui.theme.UTubeTheme

@Composable
internal fun SearchScreen(
    modifier: Modifier = Modifier,
) {
    PlaceholderScreen(
        title = stringResource(R.string.feature_search_title),
        description = stringResource(R.string.feature_search_description),
        icon = Icons.Outlined.Search,
        modifier = modifier,
    )
}

@Preview(showBackground = true)
@Composable
private fun SearchScreenPreview() {
    UTubeTheme(dynamicColor = false) {
        SearchScreen()
    }
}
