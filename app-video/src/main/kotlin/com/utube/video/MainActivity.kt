package com.utube.video

import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utube.core.data.model.ThemeMode
import com.utube.core.player.PlaybackController
import com.utube.core.ui.pip.PipHost
import com.utube.core.ui.theme.UTubeTheme
import com.utube.video.ui.VideoApp
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity(), PipHost {

    private val viewModel: MainViewModel by viewModels()

    @Inject
    lateinit var playback: PlaybackController

    /** The player whose playing video may go into PiP, if any. */
    private var pipOwner: Any? = null
    private var pipAspectRatio = Rational(16, 9)

    private val supportsPip: Boolean by lazy {
        packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Not again when the activity is recreated: the link was opened then.
        if (savedInstanceState == null) openLink(intent)

        setContent {
            val preferences by viewModel.preferences.collectAsStateWithLifecycle()
            val darkTheme = when (preferences.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            // Keep system bar icons readable when the in-app theme differs from the system's.
            DisposableEffect(darkTheme) {
                val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { darkTheme }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }
            // The setting can change while a video is eligible.
            DisposableEffect(preferences.pictureInPicture) {
                updatePipParams()
                onDispose {}
            }

            UTubeTheme(
                darkTheme = darkTheme,
                amoled = preferences.amoled,
                dynamicColor = preferences.dynamicColor,
            ) {
                val link by viewModel.link.collectAsStateWithLifecycle()
                VideoApp(link = link, onLinkOpened = viewModel::onLinkOpened)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openLink(intent)
    }

    /** A YouTube link that was tapped, or shared to the app from another one. */
    private fun openLink(intent: Intent) {
        val text = when (intent.action) {
            Intent.ACTION_VIEW -> intent.dataString
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            else -> return
        }
        if (!viewModel.open(text)) Toast.makeText(this, R.string.link_not_supported, Toast.LENGTH_SHORT).show()
    }

    override fun setPipEligible(owner: Any, eligible: Boolean, aspectRatio: Rational?) {
        when {
            eligible -> {
                pipOwner = owner
                aspectRatio?.let { pipAspectRatio = it }
            }
            pipOwner === owner -> pipOwner = null
            else -> return
        }
        updatePipParams()
    }

    private val pipAllowed: Boolean
        get() = supportsPip && pipOwner != null && viewModel.preferences.value.pictureInPicture

    private fun pipParams(): PictureInPictureParams =
        PictureInPictureParams.Builder()
            .setAspectRatio(pipAspectRatio)
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    // Android 12+: the system enters PiP itself on the home gesture, with a smooth animation.
                    setAutoEnterEnabled(pipAllowed)
                    setSeamlessResizeEnabled(true)
                }
            }
            .build()

    private fun updatePipParams() {
        if (!supportsPip) return
        runCatching { setPictureInPictureParams(pipParams()) }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && pipAllowed) {
            runCatching { enterPictureInPictureMode(pipParams()) }
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        // Closing the PiP window stops the activity without resuming it: stop watching, as YouTube does.
        if (!isInPictureInPictureMode && lifecycle.currentState == Lifecycle.State.CREATED) {
            playback.pause()
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !viewModel.preferences.value.backgroundPlay) {
            playback.pause()
        }
    }
}
