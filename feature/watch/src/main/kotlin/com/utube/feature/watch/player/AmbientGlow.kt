package com.utube.feature.watch.player

import android.graphics.Bitmap
import android.view.TextureView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

/**
 * The video's colors, for the glow around it (YouTube's ambient mode): now and then a tiny copy of
 * the picture, which is a blur once it's drawn large, fading from one to the next.
 */
@Stable
internal class AmbientColors {
    /** Where the video is drawn. */
    var texture: TextureView? = null

    private var before by mutableStateOf<ImageBitmap?>(null)
    private var now by mutableStateOf<ImageBitmap?>(null)
    private val blend = Animatable(1f)

    /** Follows the video until cancelled. */
    suspend fun follow() {
        while (true) {
            copyFrame()?.let { frame ->
                before = now
                now = frame
                blend.snapTo(0f)
                blend.animateTo(1f, tween(BLEND_MS, easing = LinearEasing))
            }
            delay(REST_MS)
        }
    }

    private fun copyFrame(): ImageBitmap? {
        val view = texture?.takeIf { it.isAvailable && it.width > 0 && it.height > 0 } ?: return null
        val bitmap = Bitmap.createBitmap(COPY_WIDTH, COPY_HEIGHT, Bitmap.Config.ARGB_8888)
        return view.getBitmap(bitmap).asImageBitmap()
    }

    /** The glow, filling [modifier], with [scrim] over it to keep it soft and text readable. */
    @Composable
    fun Glow(scrim: Brush, modifier: Modifier = Modifier) {
        Canvas(modifier) {
            val area = IntSize(size.width.toInt(), size.height.toInt())
            before?.let { drawImage(it, dstSize = area, filterQuality = FilterQuality.High) }
            now?.let { drawImage(it, dstSize = area, alpha = blend.value, filterQuality = FilterQuality.High) }
            if (now != null) drawRect(scrim)
        }
    }

    private companion object {
        const val COPY_WIDTH = 16
        const val COPY_HEIGHT = 9
        const val BLEND_MS = 700
        const val REST_MS = 800L
    }
}

/** Keeps [colors] up to date while the video plays on screen; paused, they stay as they are. */
@Composable
internal fun FollowColors(colors: AmbientColors, isPlaying: Boolean) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(colors, isPlaying, lifecycle) {
        if (isPlaying) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { colors.follow() }
    }
}
