package com.utube.core.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import java.io.File
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import com.utube.core.extractor.model.ResolvedVideo
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

@OptIn(UnstableApi::class)
@Singleton
internal class ExoPlaybackController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mediaSources: MediaSourceFactory,
) : PlaybackController {

    private val _currentVideoId = MutableStateFlow<String?>(null)
    override val currentVideoId: StateFlow<String?> = _currentVideoId.asStateFlow()

    private val _quality = MutableStateFlow(QualityState())
    override val quality: StateFlow<QualityState> = _quality.asStateFlow()

    private val _speed = MutableStateFlow(1f)
    override val speed: StateFlow<Float> = _speed.asStateFlow()

    private val _nowPlaying = MutableStateFlow<NowPlaying?>(null)
    override val nowPlaying: StateFlow<NowPlaying?> = _nowPlaying.asStateFlow()

    private val _errors = MutableSharedFlow<PlaybackFailure>(extraBufferCapacity = 8)
    override val errors: SharedFlow<PlaybackFailure> = _errors.asSharedFlow()

    private val _skips = MutableSharedFlow<SkipEvent>(extraBufferCapacity = 8)
    override val skips: SharedFlow<SkipEvent> = _skips.asSharedFlow()

    private val _ended = MutableSharedFlow<String>(extraBufferCapacity = 8)
    override val ended: SharedFlow<String> = _ended.asSharedFlow()

    private val _sleepTimer = MutableStateFlow<SleepTimer?>(null)
    override val sleepTimer: StateFlow<SleepTimer?> = _sleepTimer.asStateFlow()
    private var sleepJob: Job? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val skipRanges = mutableMapOf<String, List<SkipRange>>()
    private var skipWatcher: Job? = null

    // Created on first use, on the main thread, and kept for the life of the process.
    private val exoPlayer: ExoPlayer by lazy(LazyThreadSafetyMode.NONE) {
        ExoPlayer.Builder(context)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            // Start with a second buffered instead of 2.5, so videos begin (and resume) sooner.
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(
                        DefaultLoadControl.DEFAULT_MIN_BUFFER_MS,
                        DefaultLoadControl.DEFAULT_MAX_BUFFER_MS,
                        /* bufferForPlaybackMs = */ 1_000,
                        /* bufferForPlaybackAfterRebufferMs = */ 2_500,
                    )
                    .build(),
            )
            .build()
            .apply { addListener(listener) }
    }

    override val player: Player get() = exoPlayer

    override fun play(video: ResolvedVideo, startPositionMs: Long, playWhenReady: Boolean) {
        val source = mediaSources.create(video)
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
            .build()
        _quality.value = QualityState()
        _currentVideoId.value = video.details.id
        _nowPlaying.value = video.details.let { NowPlaying(it.id, it.title, it.channel.name, it.thumbnails) }
        exoPlayer.setMediaSource(source, startPositionMs)
        exoPlayer.playWhenReady = playWhenReady
        exoPlayer.prepare()
        startService()
    }

    override fun playFile(nowPlaying: NowPlaying, path: String, startPositionMs: Long) {
        val item = MediaItem.Builder()
            .setMediaId(nowPlaying.videoId)
            .setUri(Uri.fromFile(File(path)))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(nowPlaying.title)
                    .setArtist(nowPlaying.channelName)
                    .setArtworkUri(nowPlaying.thumbnails.maxByOrNull { it.width }?.url?.let(Uri::parse))
                    .build(),
            )
            .build()
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
            .build()
        _quality.value = QualityState()
        _currentVideoId.value = nowPlaying.videoId
        _nowPlaying.value = nowPlaying
        exoPlayer.setMediaSource(ProgressiveMediaSource.Factory(DefaultDataSource.Factory(context)).createMediaSource(item), startPositionMs)
        exoPlayer.playWhenReady = true
        exoPlayer.prepare()
        startService()
    }

    override fun setSkipRanges(videoId: String, ranges: List<SkipRange>) {
        if (skipRanges.size > MAX_SKIP_ENTRIES) skipRanges.clear()
        skipRanges[videoId] = ranges
        updateSkipWatcher()
    }

    override fun setQuality(quality: VideoQuality?) {
        val parameters = exoPlayer.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO)
        if (quality != null) {
            val group = exoPlayer.currentTracks.groups.firstOrNull { it.type == C.TRACK_TYPE_VIDEO } ?: return
            val tracks = (0 until group.length).filter {
                group.isTrackSupported(it) && group.getTrackFormat(it).toQuality() == quality
            }
            if (tracks.isEmpty()) return
            parameters.addOverride(TrackSelectionOverride(group.mediaTrackGroup, tracks))
        }
        exoPlayer.trackSelectionParameters = parameters.build()
        _quality.update { it.copy(selected = quality) }
    }

    override fun setSpeed(speed: Float) {
        val value = speed.coerceIn(MIN_SPEED, MAX_SPEED)
        exoPlayer.playbackParameters = PlaybackParameters(value)
        // Faster than the audio can be stretched, the sound is dropped so the video can keep up.
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, value > MAX_AUDIO_SPEED)
            .build()
        _speed.value = value
    }

    override fun setSleepTimer(timer: SleepTimer?) {
        sleepJob?.cancel()
        _sleepTimer.value = timer
        if (timer is SleepTimer.After) {
            sleepJob = scope.launch {
                delay(timer.minutes * 60_000L)
                exoPlayer.pause()
                _sleepTimer.value = null
            }
        }
    }

    override fun currentPositionMs(): Long = exoPlayer.currentPosition

    override fun pause() = exoPlayer.pause()

    override fun stop() {
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        _currentVideoId.value = null
        _nowPlaying.value = null
        _quality.value = QualityState()
        updateSkipWatcher()
    }

    /** The media session service publishes the player; Media3 moves it to the foreground while playing. */
    private fun startService() {
        try {
            context.startService(Intent(context, PlaybackService::class.java))
        } catch (e: IllegalStateException) {
            // Background start restrictions: the app isn't visible, so there's nothing to keep alive.
            Log.w(TAG, "Couldn't start the playback service", e)
        }
    }

    /** Polls the position while a video with skip ranges plays, and jumps over them. */
    private fun updateSkipWatcher() {
        val ranges = _currentVideoId.value?.let(skipRanges::get).orEmpty()
        if (ranges.isEmpty() || !exoPlayer.isPlaying) {
            skipWatcher?.cancel()
            skipWatcher = null
            return
        }
        if (skipWatcher?.isActive == true) return
        skipWatcher = scope.launch {
            while (isActive) {
                val videoId = _currentVideoId.value ?: break
                val range = skipRanges[videoId]?.skipAt(exoPlayer.currentPosition)
                if (range != null) {
                    exoPlayer.seekTo(range.endMs)
                    _skips.tryEmit(SkipEvent(videoId, range))
                }
                delay(SKIP_POLL_MS)
            }
        }
    }

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) = updateSkipWatcher()

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState != Player.STATE_ENDED) return
            if (_sleepTimer.value == SleepTimer.EndOfVideo) {
                _sleepTimer.value = null
            } else {
                _currentVideoId.value?.let(_ended::tryEmit)
            }
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            _speed.value = playbackParameters.speed
        }

        override fun onTracksChanged(tracks: Tracks) {
            val available = tracks.groups
                .filter { it.type == C.TRACK_TYPE_VIDEO }
                .flatMap { group -> (0 until group.length).filter(group::isTrackSupported).map { group.getTrackFormat(it) } }
                .mapNotNull { it.toQuality() }
                .distinct()
                .sortedDescending()
            _quality.update { it.copy(available = available, playing = exoPlayer.videoFormat?.toQuality()) }
        }

        override fun onEvents(player: Player, events: Player.Events) {
            if (events.contains(Player.EVENT_VIDEO_SIZE_CHANGED)) {
                _quality.update { it.copy(playing = exoPlayer.videoFormat?.toQuality()) }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val videoId = _currentVideoId.value ?: return
            val status = (error.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode
            _errors.tryEmit(PlaybackFailure(videoId, error.errorCodeName, isForbidden = status == 403))
        }
    }

    private companion object {
        const val TAG = "Playback"
        const val SKIP_POLL_MS = 250L
        const val MAX_SKIP_ENTRIES = 32
    }

    private fun Format.toQuality(): VideoQuality? {
        if (width <= 0 && height <= 0) return null
        val shortSide = if (width > 0 && height > 0) min(width, height) else maxOf(width, height)
        return VideoQuality(shortSide, if (frameRate > 0) frameRate.roundToInt() else 0)
    }
}
