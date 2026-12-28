package com.utube.feature.musicplayer

import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.Player
import androidx.media3.common.VideoSize

/** The playing song's music video. Its picture is downloaded only while this is on screen. */
@Composable
internal fun MusicPicture(viewModel: MusicPlayerViewModel, modifier: Modifier = Modifier) {
    val player = viewModel.player
    var ratio by remember { mutableFloatStateOf(player.videoSize.ratio() ?: DEFAULT_RATIO) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                videoSize.ratio()?.let { ratio = it }
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    // Also stops the picture when the app is left or the screen turns off; the sound goes on.
    LifecycleStartEffect(viewModel) {
        viewModel.setPictureVisible(true)
        onStopOrDispose { viewModel.setPictureVisible(false) }
    }
    Box(modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { context -> TextureView(context).also(player::setVideoTextureView) },
            onRelease = player::clearVideoTextureView,
            modifier = Modifier.aspectRatio(ratio, matchHeightConstraintsFirst = ratio < 1f),
        )
    }
}

private fun VideoSize.ratio(): Float? = if (width > 0 && height > 0) width * pixelWidthHeightRatio / height else null

private const val DEFAULT_RATIO = 16f / 9f
