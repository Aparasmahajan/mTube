package com.utube.core.ui.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.utube.core.data.repository.CommentsState
import com.utube.core.extractor.model.Comment
import com.utube.core.extractor.model.TextFormat
import com.utube.core.ui.R
import com.utube.core.ui.format.formatCompactCount
import com.utube.core.ui.theme.BrandRed
import com.utube.core.ui.theme.linkColor

/**
 * A video's comments in a bottom sheet, with replies opening in place.
 *
 * @param onLink handles a tapped link (such as a timestamp); returns false to open it elsewhere.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentsSheet(
    state: CommentsState,
    onLoadMore: () -> Unit,
    onLoadReplies: (Comment) -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    onLink: (String) -> Boolean = { false },
    onAuthorClick: ((String) -> Unit)? = null,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, dragHandle = null) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp, end = 4.dp)) {
            Text(stringResource(R.string.core_ui_comments), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            state.totalCount?.let {
                Text(
                    formatCompactCount(it),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, stringResource(R.string.core_ui_close)) }
        }
        HorizontalDivider()
        val error = state.error
        when {
            state.comments.isEmpty() && state.isLoading -> LoadingState(Modifier.fillMaxHeight(0.6f))
            state.comments.isEmpty() && error != null -> ErrorState(error, onRetry, Modifier.fillMaxHeight(0.6f))
            state.comments.isEmpty() -> MessageState(
                stringResource(if (state.isDisabled) R.string.core_ui_comments_disabled else R.string.core_ui_comments_empty),
                Modifier.fillMaxHeight(0.6f),
            )
            else -> {
                val listState = rememberLazyListState()
                if (state.nextPage != null) listState.OnNearEnd(onNearEnd = onLoadMore)
                LazyColumn(state = listState, modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
                    items(state.comments, key = Comment::id) { comment ->
                        Column {
                            CommentRow(comment, onLink, onAuthorClick)
                            Replies(comment, state.replies[comment.id], onLoadReplies, onLink, onAuthorClick)
                        }
                    }
                    if (state.isLoading || error != null) {
                        item(key = "footer") { PagingFooter(state.isLoading, error, onLoadMore) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Replies(
    comment: Comment,
    replies: CommentsState.Replies?,
    onLoadReplies: (Comment) -> Unit,
    onLink: (String) -> Boolean,
    onAuthorClick: ((String) -> Unit)?,
) {
    if (comment.replies == null) return
    Column(Modifier.padding(start = 44.dp)) {
        replies?.items?.forEach { CommentRow(it, onLink, onAuthorClick) }
        when {
            replies?.isLoading == true -> CircularProgressIndicator(Modifier.padding(16.dp).size(20.dp), strokeWidth = 2.dp)
            replies == null || replies.nextPage != null -> Text(
                text = if (replies == null) {
                    pluralStringResource(R.plurals.core_ui_replies, comment.replyCount, comment.replyCount)
                } else {
                    stringResource(R.string.core_ui_more_replies)
                },
                color = linkColor,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier
                    .clickable { onLoadReplies(comment) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun CommentRow(comment: Comment, onLink: (String) -> Boolean, onAuthorClick: ((String) -> Unit)?) {
    val channelId = comment.authorChannelId
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Avatar(
            comment.authorAvatars,
            Modifier
                .size(28.dp)
                .clickable(enabled = channelId != null && onAuthorClick != null) { channelId?.let { onAuthorClick?.invoke(it) } },
            name = comment.author.removePrefix("@"),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (comment.isPinned) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.PushPin, null, Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.core_ui_comment_pinned), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(
                listOfNotNull(comment.author.ifBlank { null }, comment.publishedText).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (comment.isCreator) FontWeight.Bold else FontWeight.Normal,
                color = if (comment.isCreator) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            CommentText(comment, onLink)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.ThumbUp, stringResource(R.string.core_ui_comment_likes), Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                comment.likeCount?.takeIf { it > 0 }?.let {
                    Spacer(Modifier.width(6.dp))
                    Text(formatCompactCount(it), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (comment.isHearted) {
                    Spacer(Modifier.width(16.dp))
                    Icon(Icons.Filled.Favorite, stringResource(R.string.core_ui_comment_hearted), Modifier.size(14.dp), tint = BrandRed)
                }
            }
        }
    }
}

/** Long comments show four lines until tapped, as on YouTube. */
@Composable
private fun CommentText(comment: Comment, onLink: (String) -> Boolean) {
    var expanded by remember(comment.id) { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    val links = linkColor
    val text = remember(comment.id, links) {
        if (comment.textFormat != TextFormat.HTML) return@remember AnnotatedString(comment.text)
        AnnotatedString.fromHtml(
            comment.text,
            linkStyles = TextLinkStyles(SpanStyle(color = links)),
            linkInteractionListener = LinkInteractionListener { link ->
                val url = (link as? LinkAnnotation.Url)?.url ?: return@LinkInteractionListener
                if (!onLink(url)) runCatching { uriHandler.openUri(url) }
            },
        )
    }
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        maxLines = if (expanded) Int.MAX_VALUE else 4,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.clickable { expanded = !expanded },
    )
}
