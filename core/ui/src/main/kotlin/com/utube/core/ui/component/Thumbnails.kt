package com.utube.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.utube.core.extractor.model.Thumbnail
import com.utube.core.ui.format.formatDuration
import com.utube.core.ui.format.liveLabel
import com.utube.core.ui.theme.BrandRed
import kotlin.math.absoluteValue

/** The smallest thumbnail at least [minWidth] px wide, else the largest there is. */
fun List<Thumbnail>.bestUrl(minWidth: Int = 480): String? =
    filter { it.width >= minWidth }.minByOrNull { it.width }?.url
        ?: maxByOrNull { it.width }?.url

/** 16:9 video thumbnail with a duration (or LIVE) badge in the corner. */
@Composable
fun VideoThumbnail(
    thumbnails: List<Thumbnail>,
    durationSeconds: Long?,
    isLive: Boolean,
    modifier: Modifier = Modifier,
    minWidth: Int = 480,
    shape: Shape = RectangleShape,
    /** When set, the watched part of the video is drawn as a red bar, as on YouTube. */
    videoId: String? = null,
    /** Drawn between the image and the badge. */
    overImage: (@Composable () -> Unit)? = null,
) {
    val watched = videoId?.let { LocalWatchProgress.current[it] }
    Box(
        modifier = modifier
            .aspectRatio(16f / 9f)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        AsyncImage(
            model = thumbnails.bestUrl(minWidth),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        overImage?.invoke()
        val badge = when {
            isLive -> liveLabel()
            durationSeconds != null -> formatDuration(durationSeconds)
            else -> null
        }
        if (badge != null) {
            Text(
                text = badge,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .background(if (isLive) BrandRed else Color.Black.copy(alpha = 0.8f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
        if (watched != null && watched > 0f) {
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(4.dp)
                    .drawBehind {
                        drawRect(Color.Gray.copy(alpha = 0.6f))
                        drawRect(BrandRed, size = size.copy(width = size.width * watched.coerceAtLeast(0.03f)))
                    },
            )
        }
    }
}

/** Round channel avatar; falls back to the channel's initial on a colored circle. */
@Composable
fun Avatar(
    thumbnails: List<Thumbnail>,
    modifier: Modifier = Modifier,
    name: String? = null,
) {
    val url = thumbnails.bestUrl(minWidth = 88)
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(if (url == null && name != null) avatarColor(name) else MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else if (!name.isNullOrBlank()) {
            Text(
                text = name.trim().first().uppercase(),
                color = Color.White,
                style = MaterialTheme.typography.titleSmall,
            )
        }
    }
}

private val AVATAR_COLORS = listOf(
    Color(0xFF5C6BC0), Color(0xFF26A69A), Color(0xFFEF6C00), Color(0xFF8E24AA),
    Color(0xFF43A047), Color(0xFF1E88E5), Color(0xFFD81B60), Color(0xFF6D4C41),
)

private fun avatarColor(name: String): Color = AVATAR_COLORS[name.hashCode().absoluteValue % AVATAR_COLORS.size]
