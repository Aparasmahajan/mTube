package com.utube.core.player

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.utube.core.player.music.MusicController
import com.utube.core.player.music.MusicLibraryTree
import com.utube.core.player.music.MusicSessionButtons
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Keeps the app's player ([SessionPlayerHost]) alive outside the activity: media notification, lock-screen and
 * Bluetooth controls, and audio after the app is backgrounded. Media3 moves the service to the
 * foreground while playing and back when paused.
 *
 * It's a library service so the music app can be browsed from Android Auto ([MusicLibraryTree]);
 * the music app's manifest adds the browser intent filter. The video app has no library.
 */
@OptIn(UnstableApi::class)
@AndroidEntryPoint
class PlaybackService : MediaLibraryService() {

    @Inject
    lateinit var playback: SessionPlayerHost

    @Inject
    internal lateinit var musicLibrary: dagger.Lazy<MusicLibraryTree>

    @Inject
    internal lateinit var musicButtons: dagger.Lazy<MusicSessionButtons>

    private var session: MediaLibrarySession? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        val openApp = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val isMusic = playback is MusicController
        val callback = if (isMusic) musicLibrary.get() else object : MediaLibrarySession.Callback {}
        val session = MediaLibrarySession.Builder(this, playback.player, callback)
            .apply { openApp?.let(::setSessionActivity) }
            .build()
        this.session = session
        addSession(session)
        if (isMusic) {
            scope.launch { musicButtons.get().layout.collect(session::setCustomLayout) }
            scope.launch { musicLibrary.get().changed.collect { session.notifyChildrenChanged(it, Int.MAX_VALUE, null) } }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    /** Swiping the app away from recents ends playback, as YouTube does. Not while it plays in the car. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val session = session
        if (session != null && session.connectedControllers.any { session.isAutoCompanionController(it) || session.isAutomotiveController(it) }) return
        playback.stop()
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        session?.release()
        session = null
        super.onDestroy()
    }
}
