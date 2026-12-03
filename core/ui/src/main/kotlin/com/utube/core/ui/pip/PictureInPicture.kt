package com.utube.core.ui.pip

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer

/**
 * Implemented by the activity. A screen showing a playing video marks itself eligible; the
 * activity then enters picture-in-picture when the user leaves the app (if the setting allows).
 */
interface PipHost {
    /**
     * [owner] identifies the calling screen, so a page leaving after the next one appeared
     * (navigation transitions overlap) can't revoke the newer page's eligibility.
     */
    fun setPipEligible(owner: Any, eligible: Boolean, aspectRatio: Rational?)
}

fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Whether the hosting activity is currently in picture-in-picture mode. */
@Composable
fun rememberIsInPipMode(): Boolean {
    val activity = LocalContext.current.findActivity() as? ComponentActivity ?: return false
    var inPip by remember(activity) { mutableStateOf(activity.isInPictureInPictureMode) }
    DisposableEffect(activity) {
        val listener = Consumer<PictureInPictureModeChangedInfo> { inPip = it.isInPictureInPictureMode }
        activity.addOnPictureInPictureModeChangedListener(listener)
        onDispose { activity.removeOnPictureInPictureModeChangedListener(listener) }
    }
    return inPip
}

/** [width]:[height] clamped to the range Android accepts for picture-in-picture windows. */
fun pipAspectRatio(width: Int, height: Int): Rational? {
    if (width <= 0 || height <= 0) return null
    val ratio = width.toFloat() / height
    return when {
        ratio > MAX_RATIO -> Rational(239, 100)
        ratio < 1 / MAX_RATIO -> Rational(100, 239)
        else -> Rational(width, height)
    }
}

private const val MAX_RATIO = 2.39f
