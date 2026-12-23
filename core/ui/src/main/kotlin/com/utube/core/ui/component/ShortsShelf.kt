package com.utube.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.utube.core.extractor.model.VideoSummary
import com.utube.core.ui.R
import com.utube.core.ui.format.viewsText
import com.utube.core.ui.theme.BrandRed

/** Shorts between the videos of a feed: two by two, edge to edge, as on YouTube's Home. */
@Composable
fun ShortsShelf(shorts: List<VideoSummary>, onShortClick: (String) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Icon(Icons.Filled.Slideshow, contentDescription = null, tint = BrandRed, modifier = Modifier.size(24.dp))
            Text(stringResource(R.string.core_ui_shorts), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        shorts.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                pair.forEach { short -> ShortCard(short, { onShortClick(short.id) }, Modifier.weight(1f)) }
                if (pair.size == 1) Box(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ShortCard(short: VideoSummary, onClick: () -> Unit, modifier: Modifier) {
    Box(
        modifier
            .aspectRatio(2f / 3f)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick),
    ) {
        AsyncImage(
            model = short.thumbnails.bestUrl(minWidth = 400),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))))
                .padding(start = 10.dp, end = 10.dp, top = 32.dp, bottom = 10.dp),
        ) {
            Text(
                short.title,
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            short.viewCount?.let {
                Text(viewsText(it), color = Color.White, style = MaterialTheme.typography.bodySmall)
            }
        }
        Box(Modifier.align(Alignment.TopEnd)) { VideoMenu(short, tint = Color.White) }
    }
}
