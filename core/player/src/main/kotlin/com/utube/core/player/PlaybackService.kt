package com.utube.core.player

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.utube.core.player.music.MusicController
import com.utube.core.player.music.MusicLibraryTree
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Keeps the app's player ([SessionPlayerHost]) alive outside the activity: media notification, lock-screen and
 * Bluetooth controls, and audio after the app is backgrounded. Media3 moves the service to the
 * foreground while playing and back when paused.
 *
 * It's a library service so the music app can be browsed from Android Auto ([MusicLibraryTree]);
 * the music app's manifest adds the browser intent filter. The video app has no library.
 */
@AndroidEntryPoint
class PlaybackService : MediaLibraryService() {

    @Inject
    lateinit var playback: SessionPlayerHost

    @Inject
    internal lateinit var musicLibrary: dagger.Lazy<MusicLibraryTree>

    private var session: MediaLibrarySession? = null

    override fun onCreate() {
        super.onCreate()
        val openApp = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val callback = if (playback is MusicController) musicLibrary.get() else object : MediaLibrarySession.Callback {}
        val session = MediaLibrarySession.Builder(this, playback.player, callback)
            .apply { openApp?.let(::setSessionActivity) }
            .build()
        this.session = session
        addSession(session)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    /** Swiping the app away from recents ends playback, as YouTube does. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        playback.stop()
        stopSelf()
    }

    override fun onDestroy() {
        session?.release()
        session = null
        super.onDestroy()
    }
}
