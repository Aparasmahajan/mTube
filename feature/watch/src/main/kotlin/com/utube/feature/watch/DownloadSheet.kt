package com.utube.feature.watch

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.utube.core.download.DownloadOption
import java.util.Locale

/** "Download quality" picker, as on YouTube: one row per quality with its approximate size. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DownloadSheet(
    options: List<DownloadOption>,
    onSelect: (DownloadOption) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 8.dp)) {
            Text(
                stringResource(R.string.feature_watch_download_quality),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            if (options.isEmpty()) {
                Text(
                    stringResource(R.string.feature_watch_download_unavailable),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp),
                )
            }
            options.forEach { option ->
                ListItem(
                    leadingContent = {
                        Icon(if (option.height == null) Icons.Outlined.Headphones else Icons.Outlined.HighQuality, contentDescription = null)
                    },
                    headlineContent = {
                        Text(if (option.height == null) stringResource(R.string.feature_watch_download_audio) else option.label)
                    },
                    supportingContent = {
                        Text(listOfNotNull(option.container, option.sizeBytes?.let(::approximateSize)).joinToString(" · "))
                    },
                    modifier = Modifier.clickable { onSelect(option) },
                )
            }
        }
    }
}

private fun approximateSize(bytes: Long): String = when {
    bytes >= 1_000_000_000 -> String.format(Locale.ROOT, "%.1f GB", bytes / 1e9)
    else -> String.format(Locale.ROOT, "%.0f MB", maxOf(bytes / 1e6, 1.0))
}
