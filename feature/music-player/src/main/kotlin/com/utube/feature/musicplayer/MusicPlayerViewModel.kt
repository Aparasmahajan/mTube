package com.utube.feature.musicplayer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import com.utube.core.data.model.MusicPlaylist
import com.utube.core.data.repository.MusicLibraryRepository
import com.utube.core.download.Download
import com.utube.core.download.DownloadManager
import com.utube.core.extractor.music.MusicItem
import com.utube.core.extractor.music.QueueFilter
import com.utube.core.player.music.MusicController
import com.utube.core.player.music.MusicPlayerState
import com.utube.core.player.music.MusicSleepTimer
import com.utube.core.player.music.toSong
import com.utube.core.player.music.toTrack
import com.utube.core.player.music.toggleCurrentDislike
import com.utube.core.ui.music.SongActions
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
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
enum class QueueMessage { PLAY_NEXT, ADDED, RADIO, DOWNLOADING, LIKED, DISLIKED, QUEUE_SAVED }

/** The song in the "Save to playlist" sheet, the phone's playlists, and which of them have it. */
data class SavingSong(val song: MusicItem.Song, val playlists: List<MusicPlaylist>, val containing: Set<Long>)

/**
 * Drives the mini-player, the full player and the queue, and implements the ⋮ menu's queue
 * actions ([SongActions]) for the whole app.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MusicPlayerViewModel @Inject constructor(
    private val controller: MusicController,
    private val downloads: DownloadManager,
    private val library: MusicLibraryRepository,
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

    /** For the music video's picture. */
    val player: Player get() = controller.player

    val likedIds: StateFlow<Set<String>> = library.likedIds.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val isCurrentLiked: StateFlow<Boolean> = combine(controller.state, library.likedIds) { state, liked -> state.current?.videoId in liked }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val isCurrentDisliked: StateFlow<Boolean> = combine(controller.state, library.dislikedIds) { state, disliked -> state.current?.videoId in disliked }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val songToSave = MutableStateFlow<MusicItem.Song?>(null)

    /** What the "Save to playlist" sheet shows; null while it's closed. */
    val saving: StateFlow<SavingSong?> = songToSave
        .flatMapLatest { song ->
            if (song == null) {
                flowOf(null)
            } else {
                combine(library.playlists, library.playlistsContaining(song.videoId)) { playlists, containing -> SavingSong(song, playlists, containing) }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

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
    fun clearUpNext() = controller.clearUpNext()
    fun setSpeed(speed: Float) = controller.setSpeed(speed)

    /** Keeps the whole queue as a playlist on the phone. */
    fun saveQueue(name: String) {
        val songs = controller.state.value.queue.map { it.toSong() }.distinctBy { it.videoId }
        if (songs.isEmpty() || name.isBlank()) return
        viewModelScope.launch {
            library.addToPlaylist(library.createPlaylist(name), songs)
            _messages.tryEmit(QueueMessage.QUEUE_SAVED)
        }
    }

    /** Ends playback and empties the queue. */
    fun close() = controller.clear()

    fun tuneRadio(filter: QueueFilter) = controller.tuneRadio(filter)
    fun setVideoMode(enabled: Boolean) = controller.setVideoMode(enabled)
    fun setPictureVisible(visible: Boolean) = controller.setPictureVisible(visible)

    fun sleepAfter(minutes: Int) = controller.sleepAfter(minutes)
    fun sleepAtEndOfSong() = controller.sleepAtEndOfSong()
    fun cancelSleep() = controller.cancelSleep()

    /** Five more minutes than what's left. */
    fun extendSleep() {
        val timer = controller.state.value.sleepTimer as? MusicSleepTimer.At ?: return
        controller.sleepUntil(timer.endsAtMs + EXTEND_SLEEP_MS)
    }

    fun toggleCurrentLike() {
        controller.state.value.current?.let { toggleLike(it.toSong()) }
    }

    fun toggleCurrentDislike() {
        viewModelScope.launch {
            val song = controller.state.value.current?.videoId ?: return@launch
            controller.toggleCurrentDislike(library)
            if (song in library.dislikedIds.first()) _messages.tryEmit(QueueMessage.DISLIKED)
        }
    }

    fun startCurrentRadio() {
        controller.state.value.current?.let { startRadio(it.toSong()) }
    }

    fun saveCurrentToPlaylist() {
        controller.state.value.current?.let { saveToPlaylist(it.toSong()) }
    }

    override fun toggleLike(song: MusicItem.Song) {
        viewModelScope.launch {
            val like = song.videoId !in library.likedIds.first()
            library.setLiked(song, like)
            if (like) _messages.tryEmit(QueueMessage.LIKED)
        }
    }

    override fun saveToPlaylist(song: MusicItem.Song) {
        songToSave.value = song
    }

    fun doneSaving() {
        songToSave.value = null
    }

    fun setInPlaylist(id: Long, isIn: Boolean) {
        val song = songToSave.value ?: return
        viewModelScope.launch { if (isIn) library.addToPlaylist(id, listOf(song)) else library.removeFromPlaylist(id, song.videoId) }
    }

    fun saveToNewPlaylist(name: String) {
        val song = songToSave.value ?: return
        viewModelScope.launch { library.addToPlaylist(library.createPlaylist(name), listOf(song)) }
    }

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
        const val EXTEND_SLEEP_MS = 5 * 60_000L
    }
}
