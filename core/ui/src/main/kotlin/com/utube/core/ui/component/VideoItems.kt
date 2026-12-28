package com.utube.core.ui.component

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.NotInterested
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.utube.core.extractor.model.ChannelSummary
import com.utube.core.extractor.model.PlaylistSummary
import com.utube.core.extractor.model.VideoSummary
import com.utube.core.ui.R
import com.utube.core.ui.format.SEPARATOR
import com.utube.core.ui.format.statsLine
import com.utube.core.ui.format.subscribersText
import com.utube.core.ui.format.videoCountText
import com.utube.core.ui.theme.UTubeTheme

/**
 * Feed card: edge-to-edge thumbnail, then the channel avatar, a two-line title, a meta line
 * ("Channel · 1.2M views · 3 days ago") and an overflow menu.
 *
 * @param showActions adds like, comment and save buttons, as on YouTube's Home.
 * @param overThumbnail drawn over the thumbnail, such as a preview that plays.
 */
@Composable
fun VideoCard(
    video: VideoSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onChannelClick: ((String) -> Unit)? = null,
    showActions: Boolean = false,
    overThumbnail: (@Composable () -> Unit)? = null,
) {
    val actions = LocalVideoActions.current.takeIf { showActions }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        VideoThumbnail(
            video.thumbnails,
            video.durationSeconds,
            video.isLive,
            Modifier.fillMaxWidth(),
            minWidth = 720,
            videoId = video.id,
            overImage = overThumbnail,
        )
        Row(Modifier.padding(start = 12.dp, top = 12.dp, bottom = if (actions == null) 20.dp else 4.dp)) {
            val channelId = video.channelId
            Avatar(
                thumbnails = video.channelAvatars,
                name = video.channelName,
                modifier = Modifier
                    .size(36.dp)
                    .clickable(enabled = channelId != null && onChannelClick != null) {
                        if (channelId != null) onChannelClick?.invoke(channelId)
                    },
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = listOfNotNull(video.channelName, video.statsLine().ifBlank { null }).joinToString(SEPARATOR),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            VideoMenu(video)
        }
        if (actions != null) CardActions(video, actions)
    }
}

/** Like, comment and save, lined up with the title. */
@Composable
private fun CardActions(video: VideoSummary, actions: VideoActions) {
    val liked = video.id in LocalLikedVideos.current
    Row(Modifier.padding(start = 48.dp, bottom = 12.dp)) {
        IconToggleButton(checked = liked, onCheckedChange = { actions.toggleLike(video) }) {
            val scale by animateFloatAsState(if (liked) 1.15f else 1f, spring(Spring.DampingRatioHighBouncy), label = "like")
            Icon(
                if (liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                stringResource(R.string.core_ui_like),
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp).scale(scale),
            )
        }
        IconButton(onClick = { actions.openComments(video) }) {
            Icon(Icons.AutoMirrored.Outlined.Comment, stringResource(R.string.core_ui_comments), Modifier.size(20.dp))
        }
        IconButton(onClick = { actions.saveToPlaylist(video) }) {
            Icon(Icons.Outlined.BookmarkBorder, stringResource(R.string.core_ui_save_playlist), Modifier.size(20.dp))
        }
    }
}

/** The ⋮ menu on a video: save to Watch later or a playlist (when the app provides it), share. */
@Composable
fun VideoMenu(
    video: VideoSummary,
    tint: Color = LocalContentColor.current,
    /** More entries, at the end; call the argument to close the menu. */
    extra: (@Composable (dismiss: () -> Unit) -> Unit)? = null,
) {
    var open by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val actions = LocalVideoActions.current
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Filled.MoreVert, stringResource(R.string.core_ui_more_actions), modifier = Modifier.size(20.dp), tint = tint)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (actions != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.core_ui_save_watch_later)) },
                    leadingIcon = { Icon(Icons.Outlined.WatchLater, contentDescription = null) },
                    onClick = {
                        open = false
                        actions.saveToWatchLater(video)
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.core_ui_save_playlist)) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Outlined.PlaylistAdd, contentDescription = null) },
                    onClick = {
                        open = false
                        actions.saveToPlaylist(video)
                    },
                )
            }
            if (actions != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.core_ui_not_interested)) },
                    leadingIcon = { Icon(Icons.Outlined.NotInterested, contentDescription = null) },
                    onClick = {
                        open = false
                        actions.notInterested(video)
                    },
                )
                if (video.channelId != null) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.core_ui_dont_recommend_channel)) },
                        leadingIcon = { Icon(Icons.Outlined.RemoveCircleOutline, contentDescription = null) },
                        onClick = {
                            open = false
                            actions.dontRecommendChannel(video)
                        },
                    )
                }
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.core_ui_share)) },
                leadingIcon = { Icon(Icons.Outlined.Share, contentDescription = null) },
                onClick = {
                    open = false
                    context.shareVideo(video.id, video.title)
                },
            )
            extra?.invoke { open = false }
        }
    }
}

/** Compact row for search results and related videos: thumbnail left, text right. */
@Composable
fun VideoListItem(
    video: VideoSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        VideoThumbnail(
            video.thumbnails,
            video.durationSeconds,
            video.isLive,
            Modifier.width(168.dp),
            minWidth = 320,
            shape = RoundedCornerShape(8.dp),
            videoId = video.id,
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = video.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            video.channelName?.let { ChannelName(it, video.isChannelVerified) }
            Text(
                text = video.statsLine(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun ChannelListItem(
    channel: ChannelSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(channel.thumbnails, Modifier.size(88.dp), name = channel.name)
        Column(Modifier.weight(1f)) {
            ChannelName(channel.name, channel.isVerified, MaterialTheme.typography.titleSmall, MaterialTheme.colorScheme.onSurface)
            Text(
                text = listOfNotNull(
                    channel.subscriberCount?.let { subscribersText(it) },
                    channel.videoCount?.let { videoCountText(it) },
                ).joinToString(SEPARATOR),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun PlaylistListItem(
    playlist: PlaylistSummary,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = onClick != null) { onClick?.invoke() }
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        VideoThumbnail(
            playlist.thumbnails,
            durationSeconds = null,
            isLive = false,
            modifier = Modifier.width(168.dp),
            minWidth = 320,
            shape = RoundedCornerShape(8.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(playlist.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Outlined.PlaylistPlay, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    text = listOfNotNull(
                        stringResource(R.string.core_ui_playlist),
                        playlist.uploaderName,
                        playlist.videoCount?.let { videoCountText(it) },
                    ).joinToString(SEPARATOR),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                )
            }
        }
    }
}

@Composable
fun ChannelName(
    name: String,
    isVerified: Boolean,
    style: TextStyle = MaterialTheme.typography.bodySmall,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = name,
            style = style,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (isVerified) {
            Spacer(Modifier.width(4.dp))
            Icon(
                Icons.Filled.CheckCircle,
                contentDescription = stringResource(R.string.core_ui_verified),
                modifier = Modifier.size(12.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private val previewVideo = VideoSummary(
    id = "aqz-KE-bpKQ", title = "Big Buck Bunny 60fps 4K - Official Blender Foundation Short Film",
    channelName = "Blender", channelId = null, thumbnails = emptyList(), durationSeconds = 635,
    viewCount = 21_345_678, uploadedText = "11 years ago", isShort = false, isLive = false, isChannelVerified = true,
)

@Preview(showBackground = true)
@Composable
private fun VideoItemsPreview() {
    UTubeTheme {
        Column {
            VideoCard(previewVideo, onClick = {})
            VideoListItem(previewVideo.copy(isLive = true), onClick = {})
        }
    }
}
