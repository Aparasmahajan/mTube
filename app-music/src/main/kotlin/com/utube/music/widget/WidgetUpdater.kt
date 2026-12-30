package com.utube.music.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.RemoteViews
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.transformations
import coil3.toBitmap
import coil3.transform.RoundedCornersTransformation
import com.utube.core.data.repository.MusicLibraryRepository
import com.utube.core.player.music.MusicController
import com.utube.core.player.music.MusicTrack
import com.utube.music.MainActivity
import com.utube.music.R
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Keeps the placed widgets in step with the player. Does nothing until there is a widget. */
@Singleton
class WidgetUpdater @Inject constructor(
    @ApplicationContext private val context: Context,
    private val controller: MusicController,
    private val library: MusicLibraryRepository,
) {
    private data class Shown(val track: MusicTrack?, val isPlaying: Boolean, val isLiked: Boolean, val drawing: Int)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private val drawing = MutableStateFlow(0)

    fun start() {
        if (job != null) return
        job = scope.launch {
            combine(controller.state, library.likedIds, drawing) { state, liked, drawing ->
                // While a song loads it's as good as playing: the button would flicker otherwise.
                Shown(state.current, state.isPlaying || state.isBuffering, state.current?.videoId in liked, drawing)
            }.distinctUntilChanged().collectLatest { shown ->
                draw(shown, cover = null)
                shown.track?.artworkUrl?.let { url -> cover(url)?.let { draw(shown, it) } }
            }
        }
    }

    /** Another widget was placed, or one was resized. */
    fun redraw() = drawing.update { it + 1 }

    private suspend fun cover(url: String): Bitmap? {
        val request = ImageRequest.Builder(context)
            .data(url)
            .size(COVER_PX)
            // The launcher draws it, in its own process.
            .allowHardware(false)
            .transformations(RoundedCornersTransformation(COVER_CORNER_PX))
            .build()
        return (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
    }

    private fun draw(shown: Shown, cover: Bitmap?) {
        val views = RemoteViews(context.packageName, R.layout.music_widget).apply {
            setTextViewText(R.id.widget_title, shown.track?.title ?: context.getString(R.string.app_name))
            setTextViewText(R.id.widget_artist, shown.track?.artists ?: context.getString(R.string.widget_nothing))
            if (cover != null) setImageViewBitmap(R.id.widget_cover, cover) else setImageViewResource(R.id.widget_cover, R.drawable.ic_launcher_foreground)
            setImageViewResource(R.id.widget_play, if (shown.isPlaying) R.drawable.widget_pause else R.drawable.widget_play)
            setContentDescription(R.id.widget_play, context.getString(if (shown.isPlaying) R.string.widget_pause else R.string.widget_play))
            setImageViewResource(R.id.widget_like, if (shown.isLiked) R.drawable.widget_liked else R.drawable.widget_like)
            setContentDescription(R.id.widget_like, context.getString(if (shown.isLiked) R.string.widget_unlike else R.string.widget_like))
            val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), FLAGS)
            setOnClickPendingIntent(R.id.widget, open)
            mapOf(
                R.id.widget_like to MusicWidget.LIKE,
                R.id.widget_previous to MusicWidget.PREVIOUS,
                R.id.widget_play to MusicWidget.TOGGLE,
                R.id.widget_next to MusicWidget.NEXT,
            ).forEach { (id, action) ->
                val press = Intent(context, MusicWidget::class.java).setAction(action)
                setOnClickPendingIntent(id, if (shown.track == null) open else PendingIntent.getBroadcast(context, 0, press, FLAGS))
            }
        }
        AppWidgetManager.getInstance(context).updateAppWidget(ComponentName(context, MusicWidget::class.java), views)
    }

    companion object {
        private const val COVER_PX = 168
        private const val COVER_CORNER_PX = 30f
        private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

        fun isPlaced(context: Context): Boolean =
            AppWidgetManager.getInstance(context)?.getAppWidgetIds(ComponentName(context, MusicWidget::class.java))?.isNotEmpty() == true
    }
}
