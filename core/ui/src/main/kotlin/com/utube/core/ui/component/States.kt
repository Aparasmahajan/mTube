package com.utube.core.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.utube.core.extractor.isAgeRestricted
import com.utube.core.ui.R
import com.utube.core.ui.format.userMessage

@Composable
fun LoadingState(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

/** Centered message with an optional button, to retry unless [action] says otherwise. */
@Composable
fun MessageState(
    message: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Outlined.ErrorOutline,
    onRetry: (() -> Unit)? = null,
    action: String = stringResource(R.string.core_ui_retry),
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        if (onRetry != null) {
            FilledTonalButton(onClick = onRetry) { Text(action) }
        }
    }
}

@Composable
fun ErrorState(
    error: Throwable,
    onRetry: (() -> Unit)?,
    modifier: Modifier = Modifier,
) = MessageState(error.userMessage(), modifier, onRetry = onRetry)

/** [ErrorState] for a video. One that needs the viewer's age confirmed can only be opened on YouTube: trying again won't help. */
@Composable
fun VideoErrorState(videoId: String, error: Throwable, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    if (!error.isAgeRestricted) return ErrorState(error, onRetry, modifier)
    val context = LocalContext.current
    MessageState(
        error.userMessage(),
        modifier,
        onRetry = { context.openInYouTube(videoId) },
        action = stringResource(R.string.core_ui_open_in_youtube),
    )
}

/** Footer for paged lists: a spinner while loading, a retry button after a failure. */
@Composable
fun PagingFooter(
    isLoading: Boolean,
    error: Throwable?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .fillMaxWidth()
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            isLoading -> CircularProgressIndicator(Modifier.size(32.dp))
            error != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(error.userMessage(), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                FilledTonalButton(onClick = onRetry, modifier = Modifier.padding(top = 8.dp)) {
                    Text(stringResource(R.string.core_ui_retry))
                }
            }
        }
    }
}
