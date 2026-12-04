package com.utube.core.player.music

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.utube.core.data.repository.UserPreferencesRepository
import com.utube.core.extractor.music.MusicExtractor
import com.utube.core.extractor.music.QueuePage
import com.utube.core.player.PlaybackService
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
@Singleton
internal class ExoMusicController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sources: MusicSourceFactory,
    private val music: MusicExtractor,
    private val equalizer: AndroidMusicEqualizer,
    private val preferences: UserPreferencesRepository,
) : MusicController {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Song loudness by video id (null: unknown), for volume normalization. Main thread only. */
    private val loudness = HashMap<String, Double?>()
    private val loudnessRequests = HashSet<String>()
    private var normalizeVolume = true

    private val _state = MutableStateFlow(MusicPlayerState())
    override val state: StateFlow<MusicPlayerState> = _state.asStateFlow()

    private val _errors = MutableSharedFlow<String>(extraBufferCapacity = 4)
    override val errors: SharedFlow<String> = _errors.asSharedFlow()

    /** Where to fetch more of the current radio, if it is one. */
    private var radioContinuation: String? = null
    private var queueJob: Job? = null
    private var extending = false
    private var consecutiveErrors = 0
    private var refreshedAfterError = false

    private val exoPlayerLazy = lazy(LazyThreadSafetyMode.NONE) {
        ExoPlayer.Builder(context)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setMediaSourceFactory(sources)
            .build()
            .also {
                it.addListener(listener)
                equalizer.attach(it.audioSessionId)
            }
    }
    private val exoPlayer: ExoPlayer by exoPlayerLazy

    init {
        scope.launch {
            preferences.preferences.map { it.normalizeVolume }.distinctUntilChanged().collect {
                normalizeVolume = it
                if (exoPlayerLazy.isInitialized()) applyVolume()
            }
        }
    }

    override val player: Player get() = exoPlayer

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            publish()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            applyVolume()
            mediaItem?.mediaId?.let(::fetchLoudness)
            // Ahead of time, so the next song starts at its level.
            if (exoPlayer.nextMediaItemIndex != C.INDEX_UNSET) {
                fetchLoudness(exoPlayer.getMediaItemAt(exoPlayer.nextMediaItemIndex).mediaId)
            }
            refreshedAfterError = false
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) consecutiveErrors = 0
            maybeExtendRadio()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) consecutiveErrors = 0
        }

        override fun onPlayerError(error: PlaybackException) = recover(error)

        override fun onAudioSessionIdChanged(audioSessionId: Int) = equalizer.attach(audioSessionId)
    }

    override fun play(tracks: List<MusicTrack>, startIndex: Int, shuffle: Boolean) {
        if (tracks.isEmpty()) return
        cancelQueueLoading()
        radioContinuation = null
        setQueue(tracks, startIndex.coerceIn(tracks.indices), shuffle)
    }

    override fun startRadio(track: MusicTrack) {
        play(listOf(track))
        _state.update { it.copy(isRadio = true) }
        queueJob = loadQueue { music.queue(track.videoId, null) }
    }

    override fun playQueue(playlistId: String, videoId: String?, shuffle: Boolean) {
        cancelQueueLoading()
        _state.update { it.copy(isLoadingQueue = true) }
        queueJob = scope.launch {
            val page = fetch { music.queue(videoId, playlistId) } ?: return@launch
            val tracks = page.tracks.map { it.toTrack() }
            if (tracks.isEmpty()) {
                _errors.emit("Nothing to play")
                return@launch
            }
            radioContinuation = page.continuation?.takeIf { playlistId.startsWith("RD") }
            setQueue(tracks, tracks.indexOfFirst { it.videoId == videoId }.coerceAtLeast(0), shuffle)
            _state.update { it.copy(isRadio = radioContinuation != null) }
        }
    }

    override fun playNext(track: MusicTrack) {
        if (exoPlayer.mediaItemCount == 0) return play(listOf(track))
        exoPlayer.addMediaItem(exoPlayer.currentMediaItemIndex + 1, track.toMediaItem())
    }

    override fun addToQueue(tracks: List<MusicTrack>) {
        if (exoPlayer.mediaItemCount == 0) return play(tracks)
        exoPlayer.addMediaItems(tracks.map { it.toMediaItem() })
    }

    override fun skipTo(index: Int) {
        if (index !in 0 until exoPlayer.mediaItemCount) return
        exoPlayer.seekToDefaultPosition(index)
        ensurePlaying()
    }

    override fun removeAt(index: Int) {
        if (index in 0 until exoPlayer.mediaItemCount) exoPlayer.removeMediaItem(index)
    }

    override fun move(from: Int, to: Int) {
        val count = exoPlayer.mediaItemCount
        if (from in 0 until count && to in 0 until count && from != to) exoPlayer.moveMediaItem(from, to)
    }

    override fun togglePlayPause() {
        if (exoPlayer.isPlaying) exoPlayer.pause() else ensurePlaying()
    }

    override fun next() {
        if (exoPlayer.hasNextMediaItem()) {
            exoPlayer.seekToNextMediaItem()
            ensurePlaying()
        }
    }

    /** Like YouTube Music: back to the start of the song unless it has only just started. */
    override fun previous() {
        if (exoPlayer.currentPosition > RESTART_THRESHOLD_MS || !exoPlayer.hasPreviousMediaItem()) {
            exoPlayer.seekTo(0)
        } else {
            exoPlayer.seekToPreviousMediaItem()
        }
        ensurePlaying()
    }

    override fun seekTo(positionMs: Long) = exoPlayer.seekTo(positionMs)

    override fun toggleShuffle() {
        exoPlayer.shuffleModeEnabled = !exoPlayer.shuffleModeEnabled
    }

    override fun cycleRepeat() {
        exoPlayer.repeatMode = when (exoPlayer.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    override fun positionMs(): Long = exoPlayer.currentPosition

    override fun durationMs(): Long = exoPlayer.duration.takeIf { it != C.TIME_UNSET } ?: 0

    override fun bufferedPositionMs(): Long = exoPlayer.bufferedPosition

    override fun stop() {
        cancelQueueLoading()
        radioContinuation = null
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        publish()
    }

    private fun setQueue(tracks: List<MusicTrack>, startIndex: Int, shuffle: Boolean) {
        consecutiveErrors = 0
        exoPlayer.shuffleModeEnabled = shuffle
        val start = if (shuffle) tracks.indices.random() else startIndex
        exoPlayer.setMediaItems(tracks.map { it.toMediaItem() }, start, 0)
        exoPlayer.prepare()
        exoPlayer.play()
        startService()
        publish()
    }

    /** Turns loud songs down to YouTube's reference level, when that's on. */
    private fun applyVolume() {
        val id = exoPlayer.currentMediaItem?.mediaId
        exoPlayer.volume = if (normalizeVolume && id != null) normalizedVolume(loudness[id]) else 1f
    }

    private fun fetchLoudness(videoId: String) {
        if (videoId in loudness || !loudnessRequests.add(videoId)) return
        scope.launch {
            val db = try {
                music.loudnessDb(videoId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Offline, or not given: the song plays at full volume.
                null
            }
            loudnessRequests.remove(videoId)
            if (loudness.size > LOUDNESS_CACHE_SIZE) loudness.clear()
            loudness[videoId] = db
            if (exoPlayer.currentMediaItem?.mediaId == videoId) applyVolume()
        }
    }

    private fun ensurePlaying() {
        if (exoPlayer.playbackState == Player.STATE_IDLE) exoPlayer.prepare()
        if (exoPlayer.playbackState == Player.STATE_ENDED) exoPlayer.seekToDefaultPosition(exoPlayer.currentMediaItemIndex)
        exoPlayer.play()
        startService()
    }

    /** Appends the radio's first page after the seed song that's already playing. */
    private fun loadQueue(fetchPage: suspend () -> QueuePage): Job {
        _state.update { it.copy(isLoadingQueue = true) }
        val seed = exoPlayer.currentMediaItem?.mediaId
        return scope.launch {
            val page = fetch(block = fetchPage) ?: return@launch
            radioContinuation = page.continuation
            exoPlayer.addMediaItems(page.tracks.filter { it.videoId != seed }.map { it.toTrack().toMediaItem() })
            publish()
        }
    }

    /** Keeps a radio going: fetches more when the queue is about to run out. */
    private fun maybeExtendRadio() {
        val continuation = radioContinuation ?: return
        if (extending || exoPlayer.mediaItemCount - exoPlayer.currentMediaItemIndex > RADIO_LOOKAHEAD) return
        extending = true
        scope.launch {
            try {
                val page = fetch(showLoading = false) { music.queueMore(continuation) } ?: return@launch
                if (radioContinuation != continuation) return@launch // a new queue started meanwhile
                val known = (0 until exoPlayer.mediaItemCount).mapTo(HashSet()) { exoPlayer.getMediaItemAt(it).mediaId }
                exoPlayer.addMediaItems(page.tracks.filter { it.videoId !in known }.map { it.toTrack().toMediaItem() })
                radioContinuation = page.continuation
            } finally {
                extending = false
            }
        }
    }

    private suspend fun <T> fetch(showLoading: Boolean = true, block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Queue request failed", e)
        _errors.emit("Couldn't load the queue")
        null
    } finally {
        if (showLoading) _state.update { it.copy(isLoadingQueue = false) }
    }

    private fun cancelQueueLoading() {
        queueJob?.cancel()
        queueJob = null
        _state.update { it.copy(isLoadingQueue = false, isRadio = false) }
    }

    /**
     * A song that won't load is skipped, as YouTube Music does. Expired stream URLs (HTTP errors
     * after a long pause) get one fresh resolution at the same position first.
     */
    private fun recover(error: PlaybackException) {
        Log.w(TAG, "Playback error on ${exoPlayer.currentMediaItem?.mediaId}", error)
        val index = exoPlayer.currentMediaItemIndex
        val item = exoPlayer.currentMediaItem ?: return
        if (error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS && !refreshedAfterError) {
            refreshedAfterError = true
            val position = exoPlayer.currentPosition
            exoPlayer.replaceMediaItem(index, item.buildUpon().build())
            exoPlayer.seekTo(index, position)
            exoPlayer.prepare()
            exoPlayer.play()
            return
        }
        consecutiveErrors++
        _errors.tryEmit("Couldn't play “${item.mediaMetadata.title}”")
        if (consecutiveErrors < MAX_CONSECUTIVE_ERRORS && exoPlayer.hasNextMediaItem()) {
            exoPlayer.seekToNextMediaItem()
            exoPlayer.prepare()
            exoPlayer.play()
        }
    }

    private fun publish() {
        val count = exoPlayer.mediaItemCount
        _state.update { current ->
            current.copy(
                queue = (0 until count).map { exoPlayer.getMediaItemAt(it).toTrack() },
                currentIndex = if (count == 0) -1 else exoPlayer.currentMediaItemIndex,
                isPlaying = exoPlayer.isPlaying,
                isBuffering = exoPlayer.playbackState == Player.STATE_BUFFERING,
                shuffle = exoPlayer.shuffleModeEnabled,
                repeat = when (exoPlayer.repeatMode) {
                    Player.REPEAT_MODE_ALL -> RepeatMode.ALL
                    Player.REPEAT_MODE_ONE -> RepeatMode.ONE
                    else -> RepeatMode.OFF
                },
                isRadio = current.isRadio && count > 0,
            )
        }
    }

    private fun startService() {
        try {
            context.startService(Intent(context, PlaybackService::class.java))
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Couldn't start the playback service", e)
        }
    }

    private companion object {
        const val TAG = "MusicController"
        const val RESTART_THRESHOLD_MS = 3_000L
        const val RADIO_LOOKAHEAD = 5
        const val MAX_CONSECUTIVE_ERRORS = 3
        const val LOUDNESS_CACHE_SIZE = 500
    }
}
