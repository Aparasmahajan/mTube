package com.utube.music

import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaButtonReceiver
import com.utube.core.data.repository.MusicLibraryRepository
import dagger.Lazy
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Starts the music again on a press of play while the app isn't running. The system stops an app that
 * starts a service this way and then plays nothing, so without a queue to go on with the press is ignored.
 */
@OptIn(UnstableApi::class)
class ResumeReceiver : MediaButtonReceiver() {

    override fun shouldStartForegroundService(intent: Intent): Boolean {
        val library = library?.get() ?: return false
        // One short query, and the answer is needed before this returns.
        return runBlocking { withTimeoutOrNull(QUERY_TIMEOUT_MS) { library.queue() } } != null
    }

    companion object {
        private const val QUERY_TIMEOUT_MS = 2_000L

        /** Set by the application, which exists before any receiver runs. */
        internal var library: Lazy<MusicLibraryRepository>? = null
    }
}
