package com.utube.core.player

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Keeps the app's player ([SessionPlayerHost]) alive outside the activity: media notification, lock-screen and
 * Bluetooth controls, and audio after the app is backgrounded. Media3 moves the service to the
 * foreground while playing and back when paused.
 */
@AndroidEntryPoint
class PlaybackService : MediaSessionService() {

    @Inject
    lateinit var playback: SessionPlayerHost

    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val openApp = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val session = MediaSession.Builder(this, playback.player)
            .apply { openApp?.let(::setSessionActivity) }
            .build()
        this.session = session
        addSession(session)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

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
