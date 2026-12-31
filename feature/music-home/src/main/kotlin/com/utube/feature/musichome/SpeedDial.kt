package com.utube.feature.musichome

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.utube.core.extractor.music.MusicItem
import com.utube.core.extractor.music.artworkUrl
import com.utube.core.ui.music.ShelfHeader

/** What's gone back to most, nine to a page, one tap away: YouTube Music's Speed dial. */
@Composable
internal fun SpeedDial(items: List<MusicItem>, onItemClick: (MusicItem) -> Unit, modifier: Modifier = Modifier) {
    val pages = items.chunked(PER_PAGE)
    val pager = rememberPagerState { pages.size }
    Column(modifier) {
        ShelfHeader(stringResource(R.string.feature_music_home_speed_dial))
        HorizontalPager(pager, contentPadding = PaddingValues(horizontal = 16.dp), pageSpacing = 8.dp, verticalAlignment = Alignment.Top) { page ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                pages[page].chunked(PER_ROW).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { Tile(it, onClick = { onItemClick(it) }, Modifier.weight(1f)) }
                        repeat(PER_ROW - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        if (pages.size > 1) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
            ) {
                pages.indices.forEach { page ->
                    val alpha = if (page == pager.currentPage) 0.9f else 0.25f
                    Box(Modifier.size(6.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = alpha), CircleShape))
                }
            }
        }
    }
}

@Composable
private fun Tile(item: MusicItem, onClick: () -> Unit, modifier: Modifier) {
    Box(
        modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick),
    ) {
        AsyncImage(item.thumbnails.artworkUrl(ARTWORK_PX), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Text(
            item.title,
            // Always on a darkened picture, whatever the theme.
            color = Color.White,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))))
                .padding(start = 8.dp, end = 8.dp, top = 24.dp, bottom = 6.dp),
        )
    }
}

private const val PER_ROW = 3
private const val PER_PAGE = 9
private const val ARTWORK_PX = 360
