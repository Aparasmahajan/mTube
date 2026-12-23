package com.utube.feature.watch.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Size
import coil3.toBitmap
import com.utube.core.extractor.model.CaptionCue
import com.utube.core.extractor.model.Storyboard
import com.utube.core.extractor.model.VideoSummary
import com.utube.core.extractor.model.textAt
import com.utube.core.ui.component.VideoThumbnail
import com.utube.core.ui.component.bestUrl
import com.utube.feature.watch.R
import com.utube.feature.watch.sheet.PlayerSheetViewModel

/** The frame at [positionMs], over the seek bar while scrubbing. */
@Composable
internal fun ScrubPreview(storyboard: Storyboard, positionMs: Long, modifier: Modifier = Modifier) {
    val frame = storyboard.frameAt(positionMs) ?: return
    val context = LocalContext.current
    val sheet by produceState<Pair<String, ImageBitmap>?>(null, frame.url) {
        val request = ImageRequest.Builder(context).data(frame.url).size(Size.ORIGINAL).build()
        SingletonImageLoader.get(context).execute(request).image?.let { value = frame.url to it.toBitmap().asImageBitmap() }
    }
    Canvas(
        modifier
            .padding(bottom = 4.dp)
            .width(144.dp)
            .aspectRatio(storyboard.frameWidth.toFloat() / storyboard.frameHeight)
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black)
            .border(1.dp, Color.White.copy(alpha = 0.6f), RoundedCornerShape(8.dp)),
    ) {
        val (url, image) = sheet ?: return@Canvas
        if (url != frame.url) return@Canvas
        drawImage(
            image,
            srcOffset = IntOffset(frame.left, frame.top),
            srcSize = IntSize(storyboard.frameWidth, storyboard.frameHeight),
            dstSize = IntSize(size.width.toInt(), size.height.toInt()),
        )
    }
}

@Composable
internal fun CaptionText(captions: List<CaptionCue>, state: PlayerUiState, modifier: Modifier = Modifier) {
    val text by remember(captions, state) { derivedStateOf { captions.textAt(state.positionMs) } }
    text?.let {
        Text(
            it,
            color = Color.White,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            modifier = modifier
                .padding(horizontal = 24.dp)
                .background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(4.dp))
                .padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

/** Once a video ends: what plays next, counting down. */
@Composable
internal fun UpNextOverlay(upNext: PlayerSheetViewModel.UpNext, onPlay: () -> Unit, onCancel: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.8f))
            .padding(horizontal = 24.dp),
    ) {
        Text(
            pluralStringResource(R.plurals.feature_watch_up_next, upNext.seconds, upNext.seconds),
            color = Color.White.copy(alpha = 0.8f),
            style = MaterialTheme.typography.labelLarge,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.width(112.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(Color.DarkGray)) {
                AsyncImage(
                    upNext.video.thumbnails.bestUrl(minWidth = 320),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Column(Modifier.widthIn(max = 260.dp).weight(1f, fill = false)) {
                Text(
                    upNext.video.title,
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    upNext.video.channelName.orEmpty(),
                    color = Color.White.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(onClick = onCancel) { Text(stringResource(android.R.string.cancel), color = Color.White) }
            Button(onClick = onPlay, colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)) {
                Text(stringResource(R.string.feature_watch_play_now))
            }
        }
    }
}

/** Related videos along the bottom of a full-screen video; a tap beside them puts them away. */
@Composable
internal fun Suggestions(videos: List<VideoSummary>, onVideoClick: (String) -> Unit, onDismiss: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))))
            .pointerInput(Unit) { detectTapGestures { onDismiss() } },
    ) {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
            modifier = Modifier.align(Alignment.BottomStart),
        ) {
            items(videos, key = { it.id }) { video ->
                Column(Modifier.width(180.dp).clickable { onVideoClick(video.id) }) {
                    VideoThumbnail(video.thumbnails, video.durationSeconds, video.isLive, minWidth = 320, shape = RoundedCornerShape(8.dp), videoId = video.id)
                    Text(
                        video.title,
                        color = Color.White,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        minLines = 2,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
    }
}
