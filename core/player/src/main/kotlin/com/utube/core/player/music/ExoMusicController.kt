package com.utube.core.player.music

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder.UnshuffledShuffleOrder
import com.utube.core.data.model.SavedQueue
import com.utube.core.data.repository.MusicLibraryRepository
import com.utube.core.data.repository.UserPreferencesRepository
import com.utube.core.extractor.isAgeRestricted
import com.utube.core.extractor.music.MusicExtractor
import com.utube.core.extractor.music.QueueFilter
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
@Singleton
internal class ExoMusicController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val players: MusicPlayers,
    private val sources: MusicSourceFactory,
    private val music: MusicExtractor,
    private val equalizer: SoftwareMusicEqualizer,
    private val preferences: UserPreferencesRepository,
    private val library: MusicLibraryRepository,
    private val videos: MusicVideoFinder,
    private val radios: RadioQueues,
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

    /** The song last announced as playing, to tell a new song from the same one reloaded. */
    private var currentId: String? = null
    private var recordedId: String? = null

    /** The last queue taken over from a media browser; see [RadioQueues]. */
    private var browserQueue = 0
    private var historyPaused = false
    private var crossfadeSeconds = 0
    private var skipSilence = false

    /** Whether the listener wants queues shuffled: as last left, also for the next queue. Radios play in their own order. */
    private var shuffle = false

    /** What the player's shuffle mode was last set to other than by the listener. */
    private var ownShuffle = false

    /** The song ids in the order they had before shuffling; null while the queue is in its own order. */
    private var unshuffled: List<String>? = null
    private var disliked = emptySet<String>()
    private var watchJob: Job? = null
    private var videoJob: Job? = null
    private var sleepJob: Job? = null

    /** Turns the volume down over the sleep timer's last seconds. */
    private var fade = 1f

    private val exoPlayerLazy = lazy(LazyThreadSafetyMode.NONE) {
        players.main().also {
            it.skipSilenceEnabled = skipSilence
            // The queue itself is rearranged, so it always plays from top to bottom.
            it.setShuffleOrder(UnshuffledShuffleOrder(0))
            it.addListener(listener)
            equalizer.attach(it.audioSessionId)
        }
    }
    private val exoPlayer: ExoPlayer by exoPlayerLazy

    private val crossfaderLazy = lazy(LazyThreadSafetyMode.NONE) {
        Crossfader(scope, exoPlayer, { players.beside(exoPlayer) }, ::levelOf, ::applyVolume).also { it.seconds = crossfadeSeconds }
    }
    private val crossfader: Crossfader by crossfaderLazy

    init {
        scope.launch {
            preferences.preferences.map { it.normalizeVolume }.distinctUntilChanged().collect {
                normalizeVolume = it
                if (exoPlayerLazy.isInitialized()) applyVolume()
            }
        }
        scope.launch { preferences.preferences.map { it.historyPaused }.distinctUntilChanged().collect { historyPaused = it } }
        scope.launch {
            preferences.preferences.map { it.crossfadeSeconds }.distinctUntilChanged().collect {
                crossfadeSeconds = it
                if (crossfaderLazy.isInitialized()) crossfader.seconds = it
            }
        }
        scope.launch {
            preferences.preferences.map { it.skipSilence }.distinctUntilChanged().collect {
                skipSilence = it
                if (exoPlayerLazy.isInitialized()) exoPlayer.skipSilenceEnabled = it
            }
        }
        scope.launch { preferences.preferences.map { it.musicShuffle }.distinctUntilChanged().collect { shuffle = it } }
        scope.launch { library.dislikedIds.collect { disliked = it } }
        scope.launch { restoreQueue() }
    }

    override val player: Player get() = exoPlayer

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            publish()
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) adoptBrowserQueue()
        }

        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK) crossfader.onJump()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            crossfader.onJump()
            applyVolume()
            mediaItem?.soundId()?.let(::fetchLoudness)
            // Ahead of time, so the next song starts at its level.
            if (exoPlayer.nextMediaItemIndex != C.INDEX_UNSET) {
                fetchLoudness(exoPlayer.getMediaItemAt(exoPlayer.nextMediaItemIndex).soundId())
            }
            if (mediaItem?.mediaId != currentId || reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                currentId = mediaItem?.mediaId
                recordedId = null
                if (_state.value.videoMode) attachPictures(asked = false)
            }
            refreshedAfterError = false
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) consecutiveErrors = 0
            maybeExtendRadio()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) consecutiveErrors = 0
            watchPlayback(isPlaying)
            crossfader.onPlayingChanged(isPlaying)
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            // Turned on or off on the phone, in the car or by another app's controls.
            if (shuffleModeEnabled == ownShuffle) return
            rememberShuffle(shuffleModeEnabled)
            applyShuffle(shuffleModeEnabled)
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) cancelSleep()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED && _state.value.sleepTimer == MusicSleepTimer.EndOfSong) cancelSleep()
        }

        override fun onPlayerError(error: PlaybackException) = recover(error)

        override fun onAudioSessionIdChanged(audioSessionId: Int) = equalizer.attach(audioSessionId)
    }

    override fun play(tracks: List<MusicTrack>, startIndex: Int, shuffle: Boolean) {
        if (tracks.isEmpty()) return
        cancelQueueLoading()
        radioContinuation = null
        if (shuffle) rememberShuffle(true)
        setQueue(tracks, if (shuffle) tracks.indices.random() else startIndex.coerceIn(tracks.indices), shuffled = this.shuffle)
    }

    override fun startRadio(track: MusicTrack) {
        if (exoPlayer.currentMediaItem?.mediaId == track.videoId && exoPlayer.playbackState != Player.STATE_IDLE) {
            // Already playing: it goes on, and only what's around it changes.
            clearUpNext()
            exoPlayer.removeMediaItems(0, exoPlayer.currentMediaItemIndex)
            applyShuffle(false)
            ensurePlaying()
        } else {
            cancelQueueLoading()
            radioContinuation = null
            setQueue(listOf(track), 0, shuffled = false)
        }
        _state.update { it.copy(isRadio = true) }
        queueJob = loadQueue { music.queue(track.videoId, null) }
    }

    override fun tuneRadio(filter: QueueFilter) {
        val current = exoPlayer.currentMediaItem ?: return
        queueJob?.cancel()
        val filters = _state.value.filters.map { it.copy(isSelected = it.playlistId == filter.playlistId) }
        _state.update { it.copy(isLoadingQueue = true) }
        queueJob = scope.launch {
            val page = fetch { music.queue(null, filter.playlistId, filter.params) } ?: return@launch
            val tracks = page.tracks.filter { it.videoId != current.mediaId && it.videoId !in disliked }.map { it.toTrack().toMediaItem() }
            if (tracks.isEmpty()) return@launch
            val next = exoPlayer.currentMediaItemIndex + 1
            if (next < exoPlayer.mediaItemCount) exoPlayer.removeMediaItems(next, exoPlayer.mediaItemCount)
            exoPlayer.addMediaItems(tracks)
            radioContinuation = page.continuation
            _state.update { it.copy(isRadio = true, filters = filters) }
            if (_state.value.videoMode) attachPictures(asked = false)
        }
    }

    override fun setVideoMode(enabled: Boolean) {
        videoJob?.cancel()
        _state.update { it.copy(videoMode = enabled) }
        if (enabled) return attachPictures(asked = true)
        (0 until exoPlayer.mediaItemCount).forEach { setPicture(it, null) }
    }

    override fun setPictureVisible(visible: Boolean) {
        val metered = runCatching { context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered }.getOrNull() ?: true
        val parameters = exoPlayer.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !visible)
            .apply { if (metered) setMaxVideoSize(854, 480) else setMaxVideoSize(1280, 720) }
            .build()
        if (parameters != exoPlayer.trackSelectionParameters) exoPlayer.trackSelectionParameters = parameters
    }

    /**
     * Gives the current song its music video, and the next one ahead of time so it starts with it.
     * [asked]: the listener just turned video on, so a song without one is worth a message.
     */
    private fun attachPictures(asked: Boolean) {
        videoJob?.cancel()
        videoJob = scope.launch {
            val current = exoPlayer.currentMediaItem ?: return@launch
            val pictureId = videos.find(current.toTrack())
            if (exoPlayer.currentMediaItem?.mediaId != current.mediaId) return@launch
            if (pictureId != null) {
                setPicture(exoPlayer.currentMediaItemIndex, pictureId)
            } else if (asked) {
                _state.update { it.copy(videoMode = false) }
                _errors.emit("This song has no video")
                return@launch
            }
            val next = exoPlayer.nextMediaItemIndex.takeIf { it != C.INDEX_UNSET }?.let { exoPlayer.getMediaItemAt(it) } ?: return@launch
            val nextPicture = videos.find(next.toTrack()) ?: return@launch
            val index = (0 until exoPlayer.mediaItemCount).firstOrNull { exoPlayer.getMediaItemAt(it).mediaId == next.mediaId } ?: return@launch
            if (index != exoPlayer.currentMediaItemIndex) setPicture(index, nextPicture)
        }
    }

    /** Swaps the entry at [index] for one with (or without) a picture; the current song goes on from where it is. */
    private fun setPicture(index: Int, pictureId: String?) {
        val track = exoPlayer.getMediaItemAt(index).toTrack()
        if (track.pictureId == pictureId) return
        val item = track.copy(pictureId = pictureId).toMediaItem()
        if (index != exoPlayer.currentMediaItemIndex) return exoPlayer.replaceMediaItem(index, item)
        val position = exoPlayer.currentPosition
        exoPlayer.replaceMediaItem(index, item)
        exoPlayer.seekTo(index, position)
    }

    override fun sleepUntil(endsAtMs: Long) {
        cancelSleep()
        _state.update { it.copy(sleepTimer = MusicSleepTimer.At(endsAtMs)) }
        sleepJob = scope.launch {
            // Checked against the clock: delays stand still while the phone sleeps with nothing playing.
            while (true) {
                val left = endsAtMs - SystemClock.elapsedRealtime()
                if (left <= 0) break
                setFade(sleepVolume(left))
                delay(if (left > SLEEP_FADE_MS) minOf(left - SLEEP_FADE_MS, 1_000L) else 200L)
            }
            exoPlayer.pause()
            _state.update { it.copy(sleepTimer = null) }
            setFade(1f)
        }
    }

    override fun sleepAtEndOfSong() {
        cancelSleep()
        exoPlayer.pauseAtEndOfMediaItems = true
        _state.update { it.copy(sleepTimer = MusicSleepTimer.EndOfSong) }
    }

    override fun cancelSleep() {
        sleepJob?.cancel()
        sleepJob = null
        exoPlayer.pauseAtEndOfMediaItems = false
        _state.update { it.copy(sleepTimer = null) }
        setFade(1f)
    }

    private fun setFade(value: Float) {
        if (fade == value) return
        fade = value
        applyVolume()
    }

    /** While music plays: notes the song in the history once it has caught on, and keeps the place in the queue. */
    private fun watchPlayback(isPlaying: Boolean) {
        watchJob?.cancel()
        watchJob = scope.launch {
            if (!isPlaying) return@launch saveQueue()
            while (true) {
                delay(WATCH_INTERVAL_MS)
                val track = exoPlayer.currentMediaItem?.toTrack() ?: continue
                if (recordedId != track.videoId && exoPlayer.currentPosition >= PLAYED_AFTER_MS) {
                    recordedId = track.videoId
                    if (!historyPaused) library.recordPlay(track.toSong())
                }
                saveQueue()
            }
        }
    }

    private suspend fun saveQueue() {
        val state = _state.value
        if (state.queue.isEmpty()) return
        // A radio grows without end: the songs around the current one are enough.
        val from = (state.currentIndex - SAVED_BEFORE).coerceAtLeast(0)
        val songs = state.queue.drop(from).take(SAVED_QUEUE).map { it.toSong() }
        library.saveQueue(SavedQueue(songs, (state.currentIndex - from).coerceAtLeast(0), exoPlayer.currentPosition))
    }

    /** Brings back the last queue, paused. Nothing is looked up until it's played. */
    private suspend fun restoreQueue() {
        val saved = library.queue() ?: return
        if (exoPlayer.mediaItemCount > 0) return
        currentId = saved.songs[saved.currentIndex].videoId
        exoPlayer.setMediaItems(saved.songs.map { it.toTrack().toMediaItem() }, saved.currentIndex, saved.positionMs)
        // It was saved as it was up next, so it isn't shuffled again.
        ownShuffle = preferences.preferences.first().musicShuffle
        exoPlayer.shuffleModeEnabled = ownShuffle
        publish()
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
            if (shuffle) rememberShuffle(true)
            val start = if (shuffle) tracks.indices.random() else tracks.indexOfFirst { it.videoId == videoId }.coerceAtLeast(0)
            setQueue(tracks, start, shuffled = this@ExoMusicController.shuffle && radioContinuation == null)
            _state.update { it.copy(isRadio = radioContinuation != null, filters = page.filters) }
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

    override fun clearUpNext() {
        cancelQueueLoading()
        radioContinuation = null
        val next = exoPlayer.currentMediaItemIndex + 1
        if (next < exoPlayer.mediaItemCount) exoPlayer.removeMediaItems(next, exoPlayer.mediaItemCount)
    }

    override fun setSpeed(speed: Float) {
        exoPlayer.setPlaybackSpeed(speed)
        publish()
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
        val on = !exoPlayer.shuffleModeEnabled
        rememberShuffle(on)
        applyShuffle(on)
    }

    private fun rememberShuffle(on: Boolean) {
        ownShuffle = on
        shuffle = on
        scope.launch { preferences.setMusicShuffle(on) }
    }

    /** Shuffles from the current song on, or goes back to the queue's order; what the listener wants is not touched. */
    private fun applyShuffle(on: Boolean) {
        ownShuffle = on
        exoPlayer.shuffleModeEnabled = on
        val items = (0 until exoPlayer.mediaItemCount).map(exoPlayer::getMediaItemAt)
        if (items.isEmpty()) return
        val ids = items.map { it.mediaId }
        val before = unshuffled
        if (on) {
            unshuffled = before ?: ids
            arrange(items, shuffledOrder(exoPlayer.currentMediaItemIndex, items.size))
        } else if (before != null) {
            unshuffled = null
            arrange(items, unshuffledOrder(ids, before))
        }
    }

    /** Puts the queue's [items] in [order] around the current song, which plays on. */
    private fun arrange(items: List<MediaItem>, order: List<Int>) {
        val current = exoPlayer.currentMediaItemIndex
        val place = order.indexOf(current)
        exoPlayer.removeMediaItems(current + 1, items.size)
        exoPlayer.removeMediaItems(0, current)
        exoPlayer.addMediaItems(0, order.take(place).map(items::get))
        exoPlayer.addMediaItems(order.drop(place + 1).map(items::get))
    }

    override fun cycleRepeat() {
        exoPlayer.repeatMode = when (exoPlayer.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    override fun positionMs(): Long = exoPlayer.currentPosition

    /** Before the stream is loaded, the length the catalogue gives. */
    override fun durationMs(): Long = exoPlayer.duration.takeIf { it != C.TIME_UNSET }
        ?: exoPlayer.currentMediaItem?.toTrack()?.durationSeconds?.let { it * 1_000L } ?: 0

    override fun bufferedPositionMs(): Long = exoPlayer.bufferedPosition

    override fun stop() {
        cancelSleep()
        crossfader.release()
        exoPlayer.pause()
        exoPlayer.stop()
        publish()
    }

    override fun clear() {
        stop()
        cancelQueueLoading()
        watchJob?.cancel()
        radioContinuation = null
        currentId = null
        unshuffled = null
        exoPlayer.clearMediaItems()
        publish()
        scope.launch { library.saveQueue(SavedQueue(emptyList(), 0, 0)) }
    }

    private fun setQueue(tracks: List<MusicTrack>, startIndex: Int, shuffled: Boolean) {
        consecutiveErrors = 0
        unshuffled = null
        exoPlayer.setMediaItems(tracks.map { it.toMediaItem() }, startIndex, 0)
        applyShuffle(shuffled)
        exoPlayer.prepare()
        exoPlayer.play()
        startService()
        publish()
    }

    /** Turns loud songs down to YouTube's reference level, when that's on. */
    private fun applyVolume() {
        val gain = if (crossfaderLazy.isInitialized()) crossfader.gain else 1f
        exoPlayer.volume = gain * (exoPlayer.currentMediaItem?.let(::levelOf) ?: fade)
    }

    private fun levelOf(item: MediaItem): Float = fade * if (normalizeVolume) normalizedVolume(loudness[item.soundId()]) else 1f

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
            if (exoPlayer.currentMediaItem?.soundId() == videoId) applyVolume()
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
            exoPlayer.addMediaItems(page.tracks.filter { it.videoId != seed && it.videoId !in disliked }.map { it.toTrack().toMediaItem() })
            _state.update { it.copy(filters = page.filters) }
            publish()
            if (_state.value.videoMode) attachPictures(asked = false)
        }
    }

    /** A queue started in the car replaced this one: what's known about the old radio doesn't apply. */
    private fun adoptBrowserQueue() {
        val id = exoPlayer.currentMediaItem?.let(radios::idOf) ?: 0
        if (id == 0 || id == browserQueue) return
        browserQueue = id
        cancelQueueLoading()
        val radio = radios.radio(id)
        radioContinuation = radio?.continuation
        _state.update { it.copy(isRadio = radioContinuation != null, filters = radio?.filters.orEmpty()) }
        unshuffled = null
        applyShuffle(shuffle && radio == null)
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
                exoPlayer.addMediaItems(page.tracks.filter { it.videoId !in known && it.videoId !in disliked }.map { it.toTrack().toMediaItem() })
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
        _state.update { it.copy(isLoadingQueue = false, isRadio = false, filters = emptyList()) }
    }

    /**
     * A song that won't load is skipped, as YouTube Music does. Expired stream URLs (HTTP errors
     * after a long pause) get one fresh resolution at the same position first.
     */
    private fun recover(error: PlaybackException) {
        Log.w(TAG, "Playback error on ${exoPlayer.currentMediaItem?.mediaId}", error)
        val index = exoPlayer.currentMediaItemIndex
        val item = exoPlayer.currentMediaItem ?: return
        val wasElsewhere = sources.giveUpElsewhere(item.mediaId)
        if (wasElsewhere || error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS && !refreshedAfterError) {
            if (!wasElsewhere) refreshedAfterError = true
            val position = exoPlayer.currentPosition
            sources.forget(item.soundId())
            exoPlayer.replaceMediaItem(index, item.buildUpon().build())
            exoPlayer.seekTo(index, position)
            exoPlayer.prepare()
            exoPlayer.play()
            return
        }
        consecutiveErrors++
        val title = item.mediaMetadata.title
        _errors.tryEmit(if (error.isAgeRestricted) "“$title” needs your age confirmed on YouTube" else "Couldn't play “$title”")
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
                speed = exoPlayer.playbackParameters.speed,
                repeat = when (exoPlayer.repeatMode) {
                    Player.REPEAT_MODE_ALL -> RepeatMode.ALL
                    Player.REPEAT_MODE_ONE -> RepeatMode.ONE
                    else -> RepeatMode.OFF
                },
                isRadio = current.isRadio && count > 0,
                audio = audioInfo(),
            )
        }
    }

    private fun audioInfo(): AudioInfo? {
        if (exoPlayer.playbackState == Player.STATE_IDLE) return null
        val origin = exoPlayer.currentMediaItem?.let { sources.origin(it.mediaId) }
        return exoPlayer.audioFormat?.toAudioInfo()?.copy(source = origin?.source, page = origin?.page)
    }

    /** What's heard for this entry: its music video's sound, or the song. */
    private fun MediaItem.soundId(): String = toTrack().pictureId ?: mediaId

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
        const val WATCH_INTERVAL_MS = 5_000L

        /** A song counts as played after this long, so skipping through a queue leaves no trace. */
        const val PLAYED_AFTER_MS = 10_000L
        const val SAVED_BEFORE = 20
        const val SAVED_QUEUE = 100
    }
}
