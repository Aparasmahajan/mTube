package com.utube.feature.home

import android.view.LayoutInflater
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import com.utube.core.data.model.FeedPreviews
import com.utube.core.data.repository.StreamRepository
import com.utube.core.data.repository.UserPreferencesRepository
import com.utube.core.player.FeedPreviewPlayer
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The card that plays, and the player to show in it. */
data class HomePreview(val videoId: String, val player: Player)

/** Plays the video Home rests on, muted, when the setting and the network allow it. */
@HiltViewModel
class HomePreviewViewModel @Inject constructor(
    private val streams: StreamRepository,
    private val preferences: UserPreferencesRepository,
    private val player: FeedPreviewPlayer,
) : ViewModel() {

    private val _preview = MutableStateFlow<HomePreview?>(null)
    val preview: StateFlow<HomePreview?> = _preview.asStateFlow()

    private var target: String? = null
    private var job: Job? = null

    init {
        player.onError = ::stop
    }

    /** [videoId] is where the feed is now, or null for none. It plays after a moment there. */
    fun rest(videoId: String?) {
        if (videoId == target) return
        stop()
        target = videoId ?: return
        job = viewModelScope.launch {
            delay(REST_MS)
            if (!isAllowed()) return@launch
            try {
                // Also makes the video open faster if it's tapped: this is kept for a while.
                val video = streams.getVideo(videoId)
                _preview.value = HomePreview(videoId, player.play(video))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The thumbnail stays, and the error shows if the video is opened.
            }
        }
    }

    /** Home left the screen. */
    fun release() {
        stop()
        target = null
        player.release()
    }

    private fun stop() {
        job?.cancel()
        _preview.value = null
        player.stop()
    }

    private suspend fun isAllowed(): Boolean = when (preferences.preferences.first().feedPreviews) {
        FeedPreviews.ALWAYS -> true
        FeedPreviews.WIFI -> !player.isNetworkMetered()
        FeedPreviews.OFF -> false
    }

    override fun onCleared() {
        player.onError = null
        player.release()
    }

    private companion object {
        /** Long enough that scrolling by looks nothing up. */
        const val REST_MS = 900L
    }
}

/** A video card on screen: where its thumbnail starts and ends, in the list's pixels. */
internal data class CardOnScreen(val videoId: String, val top: Int, val bottom: Int)

/**
 * The one that should play: [current] until a third of its thumbnail has scrolled away, else the
 * topmost card with its whole thumbnail on screen.
 */
internal fun previewTarget(cards: List<CardOnScreen>, viewportEnd: Int, current: String?): String? {
    fun CardOnScreen.isShown(margin: Int) = top >= -margin && bottom <= viewportEnd + margin
    val stays = cards.firstOrNull { it.videoId == current && it.isShown(margin = (it.bottom - it.top) / 3) }
    return (stays ?: cards.firstOrNull { it.isShown(margin = 0) })?.videoId
}

/** Reports the video the list rests on; null while there's none, or while not [enabled]. */
@Composable
internal fun LazyListState.OnRest(enabled: Boolean, onRest: (String?) -> Unit) {
    val callback by rememberUpdatedState(onRest)
    LaunchedEffect(this, enabled) {
        if (!enabled) {
            callback(null)
            return@LaunchedEffect
        }
        var current: String? = null
        snapshotFlow {
            val info = layoutInfo
            val thumbnailHeight = info.viewportSize.width * 9 / 16
            info.visibleItemsInfo
                .filter { it.contentType == VIDEO }
                .map { CardOnScreen(it.key as String, it.offset, it.offset + thumbnailHeight) } to info.viewportEndOffset
        }.distinctUntilChanged().collect { (cards, viewportEnd) ->
            current = previewTarget(cards, viewportEnd, current)
            callback(current)
        }
    }
}

/** Content type of the video cards in the list. */
internal const val VIDEO = "video"

/** The video over its thumbnail, from its first frame on. */
@OptIn(UnstableApi::class)
@Composable
internal fun PreviewSurface(player: Player) {
    var hasFrame by remember(player) { mutableStateOf(false) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                hasFrame = true
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    // Black beside videos that aren't 16:9.
    Box(Modifier.fillMaxSize().background(if (hasFrame) Color.Black else Color.Transparent)) {
        AndroidView(
            factory = { context -> LayoutInflater.from(context).inflate(R.layout.feature_home_preview, null) as PlayerView },
            update = { view -> if (view.player !== player) view.player = player },
            onRelease = { view -> view.player = null },
            modifier = Modifier.fillMaxSize(),
        )
    }
}
