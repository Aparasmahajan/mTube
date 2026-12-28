package com.utube.core.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import com.utube.core.ui.pip.findActivity

/** For pages whose video reaches under the status bar: it's mostly dark, whatever the app's theme. */
@Composable
fun LightStatusBarIcons() {
    val activity = LocalContext.current.findActivity()
    DisposableEffect(activity) {
        val controller = activity?.window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        val before = controller?.isAppearanceLightStatusBars
        controller?.isAppearanceLightStatusBars = false
        onDispose { if (before != null) controller.isAppearanceLightStatusBars = before }
    }
}
