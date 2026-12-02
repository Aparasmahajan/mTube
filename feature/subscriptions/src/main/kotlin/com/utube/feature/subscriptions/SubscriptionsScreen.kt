package com.utube.feature.subscriptions

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.utube.core.ui.component.PlaceholderScreen
import com.utube.core.ui.theme.UTubeTheme

@Composable
internal fun SubscriptionsScreen(
    modifier: Modifier = Modifier,
) {
    PlaceholderScreen(
        title = stringResource(R.string.feature_subscriptions_title),
        description = stringResource(R.string.feature_subscriptions_description),
        icon = Icons.Outlined.Subscriptions,
        modifier = modifier,
    )
}

@Preview(showBackground = true)
@Composable
private fun SubscriptionsScreenPreview() {
    UTubeTheme(dynamicColor = false) {
        SubscriptionsScreen()
    }
}
