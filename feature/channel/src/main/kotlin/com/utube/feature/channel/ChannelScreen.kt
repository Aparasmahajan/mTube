package com.utube.feature.channel

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.utube.core.ui.component.PlaceholderScreen
import com.utube.core.ui.theme.UTubeTheme

@Composable
internal fun ChannelScreen(
    channelId: String,
    modifier: Modifier = Modifier,
) {
    PlaceholderScreen(
        title = stringResource(R.string.feature_channel_title),
        description = stringResource(R.string.feature_channel_description, channelId),
        icon = Icons.Outlined.AccountCircle,
        modifier = modifier,
    )
}

@Preview(showBackground = true)
@Composable
private fun ChannelScreenPreview() {
    UTubeTheme(dynamicColor = false) {
        ChannelScreen(channelId = "UC_x5XG1OV2P6uZZ5FSM9Ttw")
    }
}
