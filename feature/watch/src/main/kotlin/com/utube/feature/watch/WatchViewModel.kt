package com.utube.feature.watch

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import com.utube.core.data.model.SpeedRange
import com.utube.core.data.model.UserPreferences
import com.utube.core.data.model.Playlist
import com.utube.core.data.model.toSaved
import com.utube.core.data.repository.ChannelToFollow
import com.utube.core.data.repository.CommentsLoader
import com.utube.core.data.repository.CommentsRepository
import com.utube.core.data.repository.FeedMemoryRepository
import com.utube.core.data.repository.HiddenItems
import com.utube.core.data.repository.HistoryRepository
import com.utube.core.data.repository.IntegrationsRepository
import com.utube.core.data.repository.PlaylistRepository
import com.utube.core.data.repository.SubscriptionRepository
import com.utube.core.data.repository.StreamRepository
import com.utube.core.data.repository.UserPreferencesRepository
import com.utube.core.download.Download
import com.utube.core.download.DownloadManager
import com.utube.core.download.DownloadOption
import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.model.CaptionCue
import com.utube.core.extractor.model.ChannelRef
import com.utube.core.extractor.model.Comment
import com.utube.core.extractor.model.ResolvedVideo
import com.utube.core.extractor.model.SubtitleTrack
import com.utube.core.extractor.model.TextFormat
import com.utube.core.extractor.model.Thumbnail
import com.utube.core.extractor.model.VideoDetails
import com.utube.core.extractor.model.VideoSummary
import com.utube.core.player.NowPlaying
import com.utube.core.player.PlaybackController
import com.utube.core.player.PlaybackFailure
import com.utube.core.player.QualityState
import com.utube.core.player.SkipEvent
import com.utube.core.player.SkipRange
import com.utube.core.player.SleepTimer
import com.utube.core.player.VideoQuality
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface WatchUiState {
    data object Loading : WatchUiState
    data class Error(val error: Throwable) : WatchUiState
    data class Ready(val details: VideoDetails) : WatchUiState
}

/** Saved-state key of the video a [WatchViewModel] is for. */
internal const val VIDEO_ID_ARG = "videoId"

data class CaptionsState(
    val tracks: List<SubtitleTrack> = emptyList(),
    /** Null while captions are off. */
    val selected: SubtitleTrack? = null,
    val cues: List<CaptionCue> = emptyList(),
)

/**
 * One watch page. The player itself is shared ([PlaybackController]) and outlives the page: after
 * leaving, the video keeps playing in the mini-player (or in the background). This view model
 * decides when its video should take the player:
 * - it starts playback once the video is resolved and the page is on screen, unless the video is
 *   already playing (the page was reopened from the mini-player),
 * - it remembers the position when the page leaves the screen, and takes the player back at that
 *   position if another video played in the meantime,
 * - it re-resolves once if googlevideo rejects the stream URLs (HTTP 403).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class WatchViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val streams: StreamRepository,
    private val playback: PlaybackController,
    private val integrations: IntegrationsRepository,
    private val downloads: DownloadManager,
    private val subscriptions: SubscriptionRepository,
    private val history: HistoryRepository,
    private val preferences: UserPreferencesRepository,
    private val session: WatchSession,
    private val playlists: PlaylistRepository,
    commentsRepository: CommentsRepository,
    private val memory: FeedMemoryRepository,
) : ViewModel() {

    val videoId: String = checkNotNull(savedStateHandle[VIDEO_ID_ARG]) { "Watch page without a video id" }

    init {
        session.arrived(videoId)
    }

    /** Call before opening [id] from this page (Next, a related video, a link), for Previous. */
    fun moveTo(id: String) = session.advance(videoId, id)

    /** Previous: the video played before this one, or, with none, back to the start of this one. */
    fun previous(): String? = session.back() ?: run {
        seekTo(0)
        null
    }

    private val _uiState = MutableStateFlow<WatchUiState>(WatchUiState.Loading)
    val uiState: StateFlow<WatchUiState> = _uiState.asStateFlow()

    /** What the user turned down; it leaves the related videos too, at once. */
    private var hidden = HiddenItems()

    private fun VideoDetails.without(hidden: HiddenItems) = copy(related = related.filter(hidden::allows))

    init {
        viewModelScope.launch {
            memory.hidden.collect { items ->
                hidden = items
                _uiState.update { if (it is WatchUiState.Ready) WatchUiState.Ready(it.details.without(items)) else it }
            }
        }
    }

    /** Next: a related video, as on YouTube; null until there is one. */
    val nextVideo: StateFlow<VideoSummary?> = _uiState
        .map { state -> (state as? WatchUiState.Ready)?.details?.let { session.nextOf(it) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val commentsLoader = CommentsLoader(viewModelScope, commentsRepository)
    val comments = commentsLoader.state

    fun loadComments() = commentsLoader.open(videoId)
    fun loadMoreComments() = commentsLoader.loadMore()
    fun loadReplies(comment: Comment) = commentsLoader.loadReplies(comment)

    /** Whether the video is in the "Liked videos" playlist; likes stay on the device. */
    val isLiked: StateFlow<Boolean> = playlists.playlistsContaining(videoId)
        .map { Playlist.LIKED_ID in it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun toggleLike() {
        val details = (_uiState.value as? WatchUiState.Ready)?.details ?: return
        val liked = isLiked.value
        viewModelScope.launch {
            if (liked) playlists.remove(Playlist.LIKED_ID, videoId) else playlists.add(Playlist.LIKED_ID, details.toSaved())
        }
    }

    private val _captions = MutableStateFlow(CaptionsState())
    val captions: StateFlow<CaptionsState> = _captions.asStateFlow()
    private var captionsJob: Job? = null

    /** Shows [track], or with null turns captions off; also for the videos after this one. */
    fun setCaptions(track: SubtitleTrack?) {
        session.captionLanguage = track?.language
        showCaptions(track)
    }

    private fun showCaptions(track: SubtitleTrack?) {
        captionsJob?.cancel()
        _captions.value = _captions.value.copy(selected = track, cues = emptyList())
        if (track == null) return
        captionsJob = viewModelScope.launch {
            try {
                val cues = streams.captions(track)
                _captions.value = _captions.value.copy(cues = cues)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Shown as off again, so another tap retries.
                _captions.value = _captions.value.copy(selected = null)
            }
        }
    }

    val autoplayNext: StateFlow<Boolean> = preferences.preferences
        .map { it.autoplayNext }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserPreferences().autoplayNext)

    val ambientMode: StateFlow<Boolean> = preferences.preferences
        .map { it.ambientMode }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val fullscreenProgressLine: StateFlow<Boolean> = preferences.preferences
        .map { it.fullscreenProgressLine }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun setAmbientMode(enabled: Boolean) {
        viewModelScope.launch { preferences.setAmbientMode(enabled) }
    }

    fun setAutoplayNext(enabled: Boolean) {
        viewModelScope.launch { preferences.setAutoplayNext(enabled) }
    }

    val sleepTimer: StateFlow<SleepTimer?> = playback.sleepTimer

    fun setSleepTimer(timer: SleepTimer?) = playback.setSleepTimer(timer)

    /** Quality options while this page's video is the one loaded. */
    val quality: StateFlow<QualityState> = combine(playback.currentVideoId, playback.quality) { id, quality ->
        if (id == videoId) quality else QualityState()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), QualityState())

    /** Playback speed; shared by every video. */
    val speed: StateFlow<Float> = playback.speed

    /** How far a double-tap seeks, from Settings. */
    val seekStepSeconds: StateFlow<Int> = preferences.preferences
        .map { it.seekStepSeconds }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserPreferences().seekStepSeconds)

    /** The speeds the picker offers, from Settings (as in YouTube Vanced). */
    val speedRange: StateFlow<SpeedRange> = preferences.preferences
        .map { it.speedRange }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SpeedRange())

    /** The speed while the video is pressed and held, from Settings. */
    val holdSpeed: StateFlow<Float> = preferences.preferences
        .map { it.holdSpeed }
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserPreferences().holdSpeed)

    /** The speed to go back to when a press-and-hold ends; null when not holding. */
    private var speedBeforeHold: Float? = null

    /** Whether the shared player holds this page's video. */
    val ownsPlayerState: StateFlow<Boolean> = playback.currentVideoId.map { it == videoId }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val _skipRanges = MutableStateFlow<List<SkipRange>>(emptyList())

    /** SponsorBlock segments, drawn on the seek bar. */
    val skipRanges: StateFlow<List<SkipRange>> = _skipRanges.asStateFlow()

    private val _dislikes = MutableStateFlow<Long?>(null)

    /** Estimated dislikes from Return YouTube Dislike, when enabled and known. */
    val dislikes: StateFlow<Long?> = _dislikes.asStateFlow()

    /** Segments the player just jumped over, for the "Skipped sponsor" message. */
    val skips: Flow<SkipEvent> = playback.skips.filter { it.videoId == videoId }

    val player: Player get() = playback.player

    /** This video's download, if it has one (any state). */
    val download: StateFlow<Download?> = downloads.observe(videoId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private var video: ResolvedVideo? = null

    /** A finished download of this video; played instead of streaming when present. */
    private var offline: Download? = null
    private var isOnScreen = false
    private var resumePositionMs = 0L
    private var refreshedAfterPlaybackError = false
    private var loadJob: Job? = null

    internal val ownsPlayer: Boolean get() = playback.currentVideoId.value == videoId

    /** Whether the user follows this video's channel; null until the channel is known. */
    val isSubscribed: StateFlow<Boolean> = _uiState
        .flatMapLatest { state ->
            val channelId = (state as? WatchUiState.Ready)?.details?.channel?.id
            if (channelId == null) flowOf(false) else subscriptions.isSubscribed(channelId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun toggleSubscription() {
        val channel = (_uiState.value as? WatchUiState.Ready)?.details?.channel ?: return
        val channelId = channel.id ?: return
        viewModelScope.launch {
            if (isSubscribed.value) {
                subscriptions.unsubscribe(channelId)
            } else {
                val avatar = channel.avatars.filter { it.width in 1..300 }.maxByOrNull { it.width } ?: channel.avatars.firstOrNull()
                subscriptions.subscribe(ChannelToFollow(channelId, channel.name, avatar?.url))
            }
        }
    }

    /** Plays at [speed] from now on, and remembers it for next time. */
    fun setSpeed(speed: Float) {
        speedBeforeHold = null
        playback.setSpeed(speed)
        viewModelScope.launch { preferences.setPlaybackSpeed(playback.speed.value) }
    }

    /** Press and hold, as on YouTube: [holding] plays at the hold speed until released. */
    fun hold(holding: Boolean) {
        if (!ownsPlayer) return
        if (holding) {
            if (speedBeforeHold == null) speedBeforeHold = playback.speed.value
            playback.setSpeed(holdSpeed.value)
        } else {
            speedBeforeHold?.let(playback::setSpeed)
            speedBeforeHold = null
        }
    }

    init {
        // The last speed picked, restored after an app restart.
        viewModelScope.launch {
            val prefs = preferences.preferences.first()
            val saved = prefs.speedRange.snap(prefs.playbackSpeed)
            if (saved != playback.speed.value) playback.setSpeed(saved)
        }
        load(refresh = false)
        loadExtras()
        // Keep the resume position fresh while this page's video plays (also in the mini-player).
        viewModelScope.launch {
            while (true) {
                delay(POSITION_SAVE_INTERVAL_MS)
                if (ownsPlayer) history.savePosition(videoId, playback.currentPositionMs())
            }
        }
        viewModelScope.launch {
            playback.errors.filter { it.videoId == videoId }.collect(::onPlaybackFailure)
        }
    }

    fun retry() = load(refresh = true)

    fun onScreenStarted() {
        isOnScreen = true
        if (!ownsPlayer) startPlayback()
    }

    /** The page left the screen; playback carries on (mini-player, background play). */
    fun onScreenStopped() {
        isOnScreen = false
        if (ownsPlayer) {
            resumePositionMs = playback.currentPositionMs()
            savePosition(resumePositionMs)
        }
    }

    fun setQuality(quality: VideoQuality?) {
        if (ownsPlayer) playback.setQuality(quality)
    }

    fun seekTo(positionMs: Long) {
        if (ownsPlayer) playback.player.seekTo(positionMs)
    }

    /** Qualities this video can be downloaded in; empty until the streams are resolved. */
    fun downloadOptions(): List<DownloadOption> = video?.let(downloads::options).orEmpty()

    fun startDownload(option: DownloadOption) {
        val resolved = video ?: return
        viewModelScope.launch { downloads.start(resolved, option) }
    }

    fun deleteDownload() {
        viewModelScope.launch { downloads.delete(videoId) }
    }

    private fun load(refresh: Boolean) {
        loadJob?.cancel()
        _uiState.value = WatchUiState.Loading
        loadJob = viewModelScope.launch {
            // A downloaded copy plays right away, with or without a connection.
            offline = downloads.completed(videoId)
            // Pick up where the user left off last time (YouTube's resume).
            if (resumePositionMs == 0L) resumePositionMs = history.resumePosition(videoId)
            offline?.let { local ->
                _uiState.value = WatchUiState.Ready(local.toDetails())
                history.record(local.toDetails().toSaved())
                if (!ownsPlayer) startPlayback()
            }
            try {
                val resolved = streams.getVideo(videoId, refresh)
                video = resolved
                _uiState.value = WatchUiState.Ready(resolved.details.without(hidden))
                onTracks(resolved.streams.subtitles)
                history.record(resolved.details.toSaved())
                if (!ownsPlayer) startPlayback()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Offline with a download: keep showing it; only the related videos are missing.
                if (offline == null) _uiState.value = WatchUiState.Error(e)
            }
        }
    }

    private fun onTracks(tracks: List<SubtitleTrack>) {
        _captions.value = _captions.value.copy(tracks = tracks)
        val language = session.captionLanguage ?: return
        tracks.filter { it.language == language }.minByOrNull { it.isAutoGenerated }?.let(::showCaptions)
    }

    override fun onCleared() {
        // The video may keep playing in the mini-player; remember where it is now.
        if (ownsPlayer) savePosition(playback.currentPositionMs())
    }

    private fun savePosition(positionMs: Long) {
        // viewModelScope is gone in onCleared; the write is tiny and must outlive the page.
        @OptIn(DelicateCoroutinesApi::class)
        GlobalScope.launch { history.savePosition(videoId, positionMs) }
    }

    /** SponsorBlock and dislikes load alongside the video; both fail quietly. */
    private fun loadExtras() {
        viewModelScope.launch {
            val ranges = integrations.skipSegments(videoId).map { SkipRange(it.startMs, it.endMs, it.category) }
            _skipRanges.value = ranges
            if (ranges.isNotEmpty()) playback.setSkipRanges(videoId, ranges)
        }
        viewModelScope.launch {
            _dislikes.value = integrations.votes(videoId)?.dislikes
        }
    }

    private fun startPlayback() {
        if (!isOnScreen) return
        offline?.let { local ->
            playback.playFile(local.toNowPlaying(), checkNotNull(local.filePath), resumePositionMs)
            return
        }
        val resolved = video ?: return
        try {
            playback.play(resolved, resumePositionMs)
        } catch (e: ExtractorException) {
            _uiState.value = WatchUiState.Error(e)
        }
    }

    private suspend fun onPlaybackFailure(failure: PlaybackFailure) {
        if (!failure.isForbidden || refreshedAfterPlaybackError) return
        refreshedAfterPlaybackError = true
        resumePositionMs = playback.currentPositionMs()
        try {
            video = streams.getVideo(videoId, refresh = true)
            startPlayback()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _uiState.value = WatchUiState.Error(e)
        }
    }
}

/** Enough of the watch page to show a downloaded video without a connection. */
internal fun Download.toDetails() = VideoDetails(
    id = videoId,
    title = title,
    description = "",
    descriptionFormat = TextFormat.PLAIN,
    channel = ChannelRef(id = null, name = channelName, avatars = emptyList(), subscriberCount = null, isVerified = false),
    thumbnails = listOfNotNull(thumbnailUrl).map { Thumbnail(it, 0, 0) },
    durationSeconds = durationSeconds,
    viewCount = null,
    likeCount = null,
    uploadDate = null,
    uploadedText = null,
    isLive = false,
    isShort = false,
    ageLimit = 0,
    category = null,
    tags = emptyList(),
    chapters = emptyList(),
    related = emptyList(),
)

internal fun Download.toNowPlaying() =
    NowPlaying(videoId, title, channelName, listOfNotNull(thumbnailUrl).map { Thumbnail(it, 0, 0) })

private const val POSITION_SAVE_INTERVAL_MS = 10_000L

