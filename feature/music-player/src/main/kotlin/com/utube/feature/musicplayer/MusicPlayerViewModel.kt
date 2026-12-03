package com.utube.feature.musicplayer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.utube.core.extractor.music.MusicItem
import com.utube.core.player.music.MusicController
import com.utube.core.player.music.MusicPlayerState
import com.utube.core.player.music.toTrack
import com.utube.core.ui.music.SongActions
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn

data class Progress(val positionMs: Long = 0, val durationMs: Long = 0, val bufferedMs: Long = 0) {
    val fraction: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
}

/** What a queue action did, for a short confirmation. */
enum class QueueMessage { PLAY_NEXT, ADDED, RADIO }

/**
 * Drives the mini-player, the full player and the queue, and implements the ⋮ menu's queue
 * actions ([SongActions]) for the whole app.
 */
@HiltViewModel
class MusicPlayerViewModel @Inject constructor(
    private val controller: MusicController,
) : ViewModel(), SongActions {

    val state: StateFlow<MusicPlayerState> = controller.state

    /** Position, polled while someone shows it. */
    val progress: StateFlow<Progress> = flow {
        while (true) {
            emit(Progress(controller.positionMs(), controller.durationMs(), controller.bufferedPositionMs()))
            delay(PROGRESS_INTERVAL_MS)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(1_000), Progress())

    val errors: SharedFlow<String> = controller.errors

    private val _messages = MutableSharedFlow<QueueMessage>(extraBufferCapacity = 4)
    val messages: SharedFlow<QueueMessage> = _messages.asSharedFlow()

    fun togglePlayPause() = controller.togglePlayPause()
    fun next() = controller.next()
    fun previous() = controller.previous()
    fun seekTo(positionMs: Long) = controller.seekTo(positionMs)
    fun toggleShuffle() = controller.toggleShuffle()
    fun cycleRepeat() = controller.cycleRepeat()
    fun skipTo(index: Int) = controller.skipTo(index)
    fun removeAt(index: Int) = controller.removeAt(index)
    fun move(from: Int, to: Int) = controller.move(from, to)
    fun close() = controller.stop()

    override fun playNext(song: MusicItem.Song) {
        controller.playNext(song.toTrack())
        _messages.tryEmit(QueueMessage.PLAY_NEXT)
    }

    override fun addToQueue(song: MusicItem.Song) {
        controller.addToQueue(listOf(song.toTrack()))
        _messages.tryEmit(QueueMessage.ADDED)
    }

    override fun startRadio(song: MusicItem.Song) {
        controller.startRadio(song.toTrack())
        _messages.tryEmit(QueueMessage.RADIO)
    }

    private companion object {
        const val PROGRESS_INTERVAL_MS = 250L
    }
}
