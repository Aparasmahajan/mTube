package com.utube.music.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import com.utube.core.data.repository.MusicLibraryRepository
import com.utube.core.player.music.MusicController
import com.utube.core.player.music.toggleCurrentLike
import dagger.Lazy
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** The home-screen widget: what's playing, with like, previous, play and next. [WidgetUpdater] draws it. */
@AndroidEntryPoint
class MusicWidget : AppWidgetProvider() {

    @Inject
    lateinit var updater: Lazy<WidgetUpdater>

    @Inject
    lateinit var controller: Lazy<MusicController>

    @Inject
    lateinit var library: Lazy<MusicLibraryRepository>

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        updater.get().start()
        updater.get().redraw()
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action?.takeIf { it in ACTIONS } ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.Main.immediate).launch {
            try {
                val player = controller.get()
                // Just started: the last queue is on its way back from the database.
                withTimeoutOrNull(RESTORE_TIMEOUT_MS) { player.state.first { it.current != null } } ?: return@launch
                when (action) {
                    TOGGLE -> player.togglePlayPause()
                    NEXT -> player.next()
                    PREVIOUS -> player.previous()
                    LIKE -> player.toggleCurrentLike(library.get())
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val TOGGLE = "com.utube.music.widget.TOGGLE"
        const val NEXT = "com.utube.music.widget.NEXT"
        const val PREVIOUS = "com.utube.music.widget.PREVIOUS"
        const val LIKE = "com.utube.music.widget.LIKE"
        private val ACTIONS = setOf(TOGGLE, NEXT, PREVIOUS, LIKE)
        private const val RESTORE_TIMEOUT_MS = 3_000L
    }
}
