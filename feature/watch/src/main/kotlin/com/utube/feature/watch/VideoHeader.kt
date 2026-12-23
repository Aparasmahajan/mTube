package com.utube.feature.watch

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Downloading
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.utube.core.data.repository.CommentsState
import com.utube.core.download.Download
import com.utube.core.download.DownloadState
import com.utube.core.extractor.model.TextFormat
import com.utube.core.extractor.model.VideoDetails
import com.utube.core.ui.component.Avatar
import com.utube.core.ui.component.ChannelName
import com.utube.core.ui.component.PillButton
import com.utube.core.ui.component.SubscribeButton
import com.utube.core.ui.format.formatCompactCount
import com.utube.core.ui.format.timeAgoText
import com.utube.core.ui.format.viewsText
import com.utube.core.ui.theme.linkColor
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Title, "…more" line, channel row and action pills. */
@Composable
internal fun VideoHeader(
    details: VideoDetails,
    onChannelClick: (String) -> Unit,
    onShare: () -> Unit,
    onShowDescription: () -> Unit,
    liked: Boolean = false,
    onLike: () -> Unit = {},
    dislikes: Long? = null,
    download: Download? = null,
    onDownload: () -> Unit = {},
    subscribed: Boolean = false,
    onToggleSubscription: () -> Unit = {},
    onSave: (() -> Unit)? = null,
) {
    Column(Modifier.padding(top = 12.dp)) {
        Column(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onShowDescription)
                .padding(horizontal = 12.dp),
        ) {
            Text(
                text = details.title,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = MaterialTheme.typography.titleMedium.fontSize),
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Row {
                val stats = listOfNotNull(
                    details.viewCount?.let { viewsText(it) },
                    details.uploadDate?.let { timeAgoText(it) } ?: details.uploadedText,
                ).joinToString("  ")
                Text(
                    text = "$stats  ",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Text(
                    text = stringResource(R.string.feature_watch_more),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        ChannelRow(details, onChannelClick, subscribed, onToggleSubscription)

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 12.dp),
            modifier = Modifier.padding(bottom = 8.dp),
        ) {
            item { LikePill(liked, onLike, details.likeCount, dislikes) }
            item {
                PillButton(onClick = onShare) {
                    PillContent(Icons.Outlined.Share, stringResource(R.string.feature_watch_share))
                }
            }
            if (onSave != null) {
                item {
                    PillButton(onClick = onSave) {
                        PillContent(Icons.AutoMirrored.Outlined.PlaylistAdd, stringResource(R.string.feature_watch_save))
                    }
                }
            }
            item {
                PillButton(onClick = onDownload) {
                    when (download?.state) {
                        DownloadState.DONE -> PillContent(Icons.Filled.DownloadDone, stringResource(R.string.feature_watch_downloaded))
                        DownloadState.QUEUED, DownloadState.RUNNING -> PillContent(
                            Icons.Outlined.Downloading,
                            download?.progress?.let { stringResource(R.string.feature_watch_downloading_percent, (it * 100).toInt()) }
                                ?: stringResource(R.string.feature_watch_downloading),
                        )
                        else -> PillContent(Icons.Outlined.Download, stringResource(R.string.feature_watch_download))
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelRow(
    details: VideoDetails,
    onChannelClick: (String) -> Unit,
    subscribed: Boolean,
    onToggleSubscription: () -> Unit,
) {
    val channel = details.channel
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = channel.id != null) { channel.id?.let(onChannelClick) }
            .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        Avatar(channel.avatars, Modifier.size(36.dp), name = channel.name)
        Spacer(Modifier.width(12.dp))
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f, fill = false)) {
                ChannelName(channel.name, channel.isVerified, MaterialTheme.typography.titleSmall, MaterialTheme.colorScheme.onSurface)
            }
            channel.subscriberCount?.let {
                Spacer(Modifier.width(8.dp))
                Text(
                    formatCompactCount(it),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        // Subscriptions are kept on the device; offline copies have no channel id to follow.
        if (channel.id != null) {
            SubscribeButton(subscribed = subscribed, onClick = onToggleSubscription)
        }
    }
}

/** Like, kept in the "Liked videos" playlist on this device, and the dislike count to look at. */
@Composable
private fun LikePill(liked: Boolean, onLike: () -> Unit, likes: Long?, dislikes: Long?) {
    PillButton(onClick = onLike) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(36.dp).padding(horizontal = 12.dp)) {
            val scale by animateFloatAsState(if (liked) 1.15f else 1f, spring(Spring.DampingRatioHighBouncy), label = "like")
            Icon(
                if (liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                stringResource(if (liked) R.string.feature_watch_unlike else R.string.feature_watch_like),
                modifier = Modifier.size(18.dp).scale(scale),
            )
            if (likes != null) {
                Spacer(Modifier.width(6.dp))
                Text(formatCompactCount(if (liked) likes + 1 else likes), style = MaterialTheme.typography.labelLarge)
            }
            VerticalDivider(Modifier.padding(horizontal = 10.dp).height(20.dp), color = MaterialTheme.colorScheme.outline)
            Icon(Icons.Outlined.ThumbDown, stringResource(R.string.feature_watch_dislike), modifier = Modifier.size(18.dp))
            if (dislikes != null) {
                Spacer(Modifier.width(6.dp))
                Text(formatCompactCount(dislikes), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** The top comment under the video, as on YouTube; a tap opens them all. */
@Composable
internal fun CommentsTeaser(state: CommentsState, onClick: () -> Unit, modifier: Modifier = Modifier) {
    if (state.isDisabled || (state.comments.isEmpty() && !state.isLoading && state.error == null)) return
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(top = 4.dp, bottom = 16.dp),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.feature_watch_comments), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                state.totalCount?.let { Text(formatCompactCount(it), style = MaterialTheme.typography.labelLarge) }
            }
            state.comments.firstOrNull()?.let { top ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(top.authorAvatars, Modifier.size(24.dp), name = top.author.removePrefix("@"))
                    Spacer(Modifier.width(8.dp))
                    val text = remember(top) { if (top.textFormat == TextFormat.HTML) AnnotatedString.fromHtml(top.text).text else top.text }
                    Text(text, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun PillContent(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(36.dp).padding(horizontal = 12.dp)) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

/**
 * Full description in a bottom sheet, with the big stats row on top.
 *
 * @param onLink handles a tapped link; returns false to let the browser open it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DescriptionSheet(
    details: VideoDetails,
    onLink: (String) -> Boolean,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            Text(
                stringResource(R.string.feature_watch_description),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            HorizontalDivider()
            Text(
                details.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(16.dp),
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                details.likeCount?.let { Stat(formatCompactCount(it), stringResource(R.string.feature_watch_likes)) }
                details.viewCount?.let { Stat(formatCompactCount(it), stringResource(R.string.feature_watch_views)) }
                details.uploadDate?.let { date ->
                    val zoned = date.atZone(ZoneId.systemDefault())
                    Stat(
                        DateTimeFormatter.ofPattern("MMM d").format(zoned),
                        zoned.year.toString(),
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            if (details.description.isNotBlank()) {
                DescriptionText(details, onLink, Modifier.padding(horizontal = 16.dp))
            }
            details.uploadDate?.let {
                Text(
                    DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withZone(ZoneId.systemDefault()).format(it),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    }
}

@Composable
private fun Stat(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
private fun DescriptionText(details: VideoDetails, onLink: (String) -> Boolean, modifier: Modifier = Modifier) {
    val uriHandler = LocalUriHandler.current
    val links = linkColor
    val text = remember(details.description, details.descriptionFormat, links) {
        val listener = LinkInteractionListener { link ->
            val url = (link as? LinkAnnotation.Url)?.url ?: return@LinkInteractionListener
            if (!onLink(url)) runCatching { uriHandler.openUri(url) }
        }
        when (details.descriptionFormat) {
            TextFormat.HTML -> AnnotatedString.fromHtml(
                htmlString = details.description,
                linkStyles = TextLinkStyles(SpanStyle(color = links)),
                linkInteractionListener = listener,
            )
            TextFormat.PLAIN, TextFormat.MARKDOWN -> AnnotatedString(details.description)
        }
    }
    Text(text, style = MaterialTheme.typography.bodyMedium, modifier = modifier)
}
