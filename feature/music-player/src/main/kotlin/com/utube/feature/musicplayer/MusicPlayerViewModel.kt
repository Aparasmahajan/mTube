package com.utube.feature.musicplayer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.utube.core.download.Download
import com.utube.core.download.DownloadManager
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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class Progress(val positionMs: Long = 0, val durationMs: Long = 0, val bufferedMs: Long = 0) {
    val fraction: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
}

/** What a queue or download action did, for a short confirmation. */
enum class QueueMessage { PLAY_NEXT, ADDED, RADIO, DOWNLOADING }

/**
 * Drives the mini-player, the full player and the queue, and implements the ⋮ menu's queue
 * actions ([SongActions]) for the whole app.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MusicPlayerViewModel @Inject constructor(
    private val controller: MusicController,
    private val downloads: DownloadManager,
) : ViewModel(), SongActions {

    val state: StateFlow<MusicPlayerState> = controller.state

    /** The playing song's download, if it has one (saved, on its way or failed). */
    val currentDownload: StateFlow<Download?> = controller.state
        .map { it.current?.videoId }
        .distinctUntilChanged()
        .flatMapLatest { id -> if (id == null) flowOf(null) else downloads.observe(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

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

    /** Saves the playing song for offline listening. */
    fun downloadCurrent() {
        val track = controller.state.value.current ?: return
        viewModelScope.launch { downloads.startSong(track) }
    }

    /** Cancels the playing song's download, or deletes its file. */
    fun removeCurrentDownload() {
        val track = controller.state.value.current ?: return
        viewModelScope.launch { downloads.delete(track.videoId) }
    }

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

    override fun download(song: MusicItem.Song) {
        viewModelScope.launch { downloads.startSong(song.toTrack()) }
        _messages.tryEmit(QueueMessage.DOWNLOADING)
    }

    private companion object {
        const val PROGRESS_INTERVAL_MS = 250L
    }
}
