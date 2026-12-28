package com.utube.feature.musicplayer

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The color that stands out in the cover at [url]; the last one stays until the next is known. */
@Composable
internal fun artworkColor(url: String?): State<Color?> {
    val context = LocalContext.current
    val color = remember { mutableStateOf<Color?>(null) }
    LaunchedEffect(url) { color.value = if (url == null) null else loadStandoutColor(context, url) }
    return color
}

private suspend fun loadStandoutColor(context: Context, url: String): Color? = try {
    withContext(Dispatchers.Default) {
        val request = ImageRequest.Builder(context).data(url).size(SAMPLE_SIZE).allowHardware(false).build()
        SingletonImageLoader.get(context).execute(request).image?.toBitmap()?.let { bitmap ->
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            standoutColor(pixels)?.let(::Color)
        }
    }
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    null
}

/**
 * The average of the strongest hue among [pixels] (ARGB). Vivid pixels count for more, so a small
 * bright subject beats a large dull background; a grey cover gives its average grey.
 */
internal fun standoutColor(pixels: IntArray): Int? {
    if (pixels.isEmpty()) return null
    val hues = Array(HUES + 1) { FloatArray(4) }
    pixels.forEach { pixel ->
        val red = (pixel shr 16 and 0xFF) / 255f
        val green = (pixel shr 8 and 0xFF) / 255f
        val blue = (pixel and 0xFF) / 255f
        val high = max(red, max(green, blue))
        val spread = high - min(red, min(green, blue))
        val hue = when {
            spread < GREY -> null
            high == red -> ((green - blue) / spread + 6f) % 6f
            high == green -> (blue - red) / spread + 2f
            else -> (red - green) / spread + 4f
        }
        val sum = hues[if (hue == null) HUES else (hue / 6f * HUES).toInt().coerceAtMost(HUES - 1)]
        val weight = if (hue == null) GREY_WEIGHT else spread * spread
        sum[0] += red * weight
        sum[1] += green * weight
        sum[2] += blue * weight
        sum[3] += weight
    }
    val best = hues.maxBy { it[3] }
    fun channel(index: Int) = (best[index] / best[3] * 255).roundToInt().coerceIn(0, 255)
    return (0xFF shl 24) or (channel(0) shl 16) or (channel(1) shl 8) or channel(2)
}

private const val SAMPLE_SIZE = 48
private const val HUES = 12
private const val GREY = 0.12f
private const val GREY_WEIGHT = 0.004f
