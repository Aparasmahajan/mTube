package com.utube.feature.shorts

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import com.utube.core.data.model.Playlist
import com.utube.core.data.model.UserPreferences
import com.utube.core.data.model.toSaved
import com.utube.core.data.repository.ChannelToFollow
import com.utube.core.data.repository.CommentsLoader
import com.utube.core.data.repository.CommentsRepository
import com.utube.core.data.repository.FeedMemoryRepository
import com.utube.core.data.repository.HistoryRepository
import com.utube.core.data.repository.PlaylistRepository
import com.utube.core.data.repository.ShortsRepository
import com.utube.core.data.repository.StreamRepository
import com.utube.core.data.repository.SubscriptionRepository
import com.utube.core.data.repository.UserPreferencesRepository
import com.utube.core.extractor.isAgeRestricted
import com.utube.core.extractor.model.Comment
import com.utube.core.extractor.model.Thumbnail
import com.utube.core.extractor.model.VideoDetails
import com.utube.core.extractor.model.VideoLink
import com.utube.core.extractor.model.VideoSummary
import com.utube.core.player.ShortsPlayers
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface ShortsUiState {
    data object Loading : ShortsUiState
    data object Empty : ShortsUiState
    data class Error(val error: Throwable) : ShortsUiState
    data class Ready(val shorts: List<VideoSummary>) : ShortsUiState
}

/** What's known about the Shorts that were loaded for playing, by id. */
data class LoadedShorts(
    val players: Map<String, Player> = emptyMap(),
    val details: Map<String, VideoDetails> = emptyMap(),
    val failed: Set<String> = emptySet(),
    /** Those of [failed] that YouTube wants the viewer's age confirmed for. */
    val ageRestricted: Set<String> = emptySet(),
    /** The full videos their creators linked them to. */
    val fullVideos: Map<String, VideoLink> = emptyMap(),
)

/** How fast Shorts play: now, while held, and the choices. */
data class ShortsSpeed(val current: Float, val hold: Float, val offered: List<Float>)

private fun UserPreferences.toShortsSpeed() = ShortsSpeed(speedRange.forShorts.snap(shortsSpeed), holdSpeed, speedRange.forShorts.values)

/**
 * The Shorts feed: endless, one Short on screen at a time, on loop. The next one is loaded and
 * showing its first frame before it's swiped to, and the one after that is looked up, so swiping
 * never waits. The players only exist while the feed is on screen.
 *
 * Opened for one Short (from a shelf or a link), the feed starts with that one.
 */
@HiltViewModel
class ShortsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val shorts: ShortsRepository,
    private val streams: StreamRepository,
    private val players: ShortsPlayers,
    private val history: HistoryRepository,
    private val memory: FeedMemoryRepository,
    private val playlists: PlaylistRepository,
    private val subscriptions: SubscriptionRepository,
    comments: CommentsRepository,
    private val preferences: UserPreferencesRepository,
) : ViewModel() {

    private val firstVideoId: String? = savedStateHandle[VIDEO_ID_ARG]

    private val _uiState = MutableStateFlow<ShortsUiState>(ShortsUiState.Loading)
    val uiState: StateFlow<ShortsUiState> = _uiState.asStateFlow()

    private val _loaded = MutableStateFlow(LoadedShorts())
    val loaded: StateFlow<LoadedShorts> = _loaded.asStateFlow()

    val likedIds: StateFlow<Set<String>> = playlists.items(Playlist.LIKED_ID)
        .map { items -> items.mapTo(mutableSetOf()) { it.video.videoId } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val subscribedChannels: StateFlow<Set<String>> = subscriptions.subscriptions
        .map { list -> list.mapTo(mutableSetOf()) { it.channelId } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val speed: StateFlow<ShortsSpeed> = preferences.preferences
        .map { it.toShortsSpeed() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserPreferences().toShortsSpeed())

    private val commentsLoader = CommentsLoader(viewModelScope, comments)
    val comments = commentsLoader.state

    private var current: String? = null
    private var isOnScreen = false
    private var feedJob: Job? = null
    private var playJob: Job? = null
    private val retried = mutableSetOf<String>()
    private val lookedUp = mutableSetOf<String>()

    private val list: List<VideoSummary> get() = (_uiState.value as? ShortsUiState.Ready)?.shorts.orEmpty()

    init {
        players.onError = ::onPlayerError
        load(refresh = false)
        viewModelScope.launch { speed.collect { players.speed = it.current } }
        viewModelScope.launch {
            memory.hidden.collect { hidden ->
                _uiState.update { state ->
                    if (state is ShortsUiState.Ready) {
                        state.copy(shorts = state.shorts.filter { hidden.allows(it.withDetails()) })
                    } else {
                        state
                    }
                }
            }
        }
    }

    fun load(refresh: Boolean) {
        feedJob?.cancel()
        // A Short that was asked for shows at once; the feed joins behind it.
        val first = if (refresh) null else firstVideoId?.let(::placeholder)
        _uiState.value = first?.let { ShortsUiState.Ready(listOf(it)) } ?: ShortsUiState.Loading
        feedJob = viewModelScope.launch {
            val state = try {
                val found = (listOfNotNull(first) + shorts.feed(refresh)).distinctBy(VideoSummary::id)
                if (found.isEmpty()) ShortsUiState.Empty else ShortsUiState.Ready(found)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (first != null) return@launch
                ShortsUiState.Error(e)
            }
            _uiState.value = state
            // The Short on screen now has a next one to get ready.
            current?.let { if (isOnScreen) prepareAround(it) }
        }
    }

    fun onScreenStarted() {
        isOnScreen = true
        current?.let(::prepareAround)
    }

    /** Leaving the feed (or the app) frees the players; Shorts don't play in the background. */
    fun onScreenStopped() {
        isOnScreen = false
        playJob?.cancel()
        players.release()
        _loaded.update { it.copy(players = emptyMap()) }
    }

    /** Plays this Short and the ones after it at [speed], and remembers it for next time. */
    fun setSpeed(speed: Float) {
        viewModelScope.launch { preferences.setShortsSpeed(speed) }
    }

    /** [videoId] is the Short on screen: play it, from the start, on loop. */
    fun onShortShown(videoId: String) {
        current = videoId
        viewModelScope.launch { memory.markShown(listOf(videoId)) }
        if (isOnScreen) prepareAround(videoId)
        if (list.indexOfFirst { it.id == videoId } >= list.size - LOAD_MORE_BEFORE_END) loadMore()
    }

    private fun loadMore() {
        if (feedJob?.isActive == true || _uiState.value !is ShortsUiState.Ready) return
        feedJob = viewModelScope.launch {
            val more = quietly { shorts.more(list.map(VideoSummary::id)) } ?: return@launch
            _uiState.update { state ->
                if (state is ShortsUiState.Ready) state.copy(shorts = (state.shorts + more).distinctBy(VideoSummary::id)) else state
            }
            current?.let { if (isOnScreen) prepareAround(it) }
        }
    }

    private fun prepareAround(videoId: String) {
        val upcoming = list.dropWhile { it.id != videoId }.drop(1).map(VideoSummary::id)
        val next = upcoming.firstOrNull()
        players.play(videoId) // at once, when it was prepared as the next one
        playJob?.cancel()
        playJob = viewModelScope.launch {
            val keep = setOfNotNull(videoId, next)
            prepare(videoId, keep)
            players.play(videoId)
            _loaded.value.details[videoId]?.let { history.record(it.toSaved()) }
            if (videoId !in lookedUp) launch { lookUpFullVideo(videoId) }
            if (next != null) prepare(next, keep)
            upcoming.getOrNull(1)?.let { id -> quietly { streams.getVideo(id) }?.let { remember(it.details) } }
        }
    }

    private suspend fun lookUpFullVideo(videoId: String) {
        val link = quietly { shorts.fullVideoOf(videoId).also { lookedUp += videoId } } ?: return
        _loaded.update { it.copy(fullVideos = it.fullVideos + (videoId to link)) }
    }

    private suspend fun prepare(videoId: String, keep: Set<String>, refresh: Boolean = false) {
        if (!refresh && players.playerFor(videoId) != null) return
        try {
            val video = streams.getVideo(videoId, refresh)
            players.prepare(video, keep)
            remember(video.details)
            _loaded.update { it.copy(failed = it.failed - videoId, ageRestricted = it.ageRestricted - videoId) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _loaded.update {
                it.copy(
                    failed = it.failed + videoId,
                    ageRestricted = if (e.isAgeRestricted) it.ageRestricted + videoId else it.ageRestricted - videoId,
                )
            }
        }
        publishPlayers()
    }

    private fun remember(details: VideoDetails) = _loaded.update { it.copy(details = it.details + (details.id to details)) }

    private fun publishPlayers() = _loaded.update { state ->
        state.copy(players = list.mapNotNull { short -> players.playerFor(short.id)?.let { short.id to it } }.toMap())
    }

    /** Usually expired links: look the Short up again, once. */
    private fun onPlayerError(videoId: String) {
        if (!retried.add(videoId)) {
            _loaded.update { it.copy(failed = it.failed + videoId) }
            return
        }
        viewModelScope.launch {
            if (!isOnScreen) return@launch
            prepare(videoId, setOfNotNull(current, videoId), refresh = true)
            if (videoId == current) players.play(videoId)
        }
    }

    fun toggleLike(videoId: String) {
        if (videoId in likedIds.value) viewModelScope.launch { playlists.remove(Playlist.LIKED_ID, videoId) } else like(videoId)
    }

    /** Double-tap only ever likes, as on YouTube. */
    fun like(videoId: String) {
        val short = list.firstOrNull { it.id == videoId } ?: return
        val saved = _loaded.value.details[videoId]?.toSaved() ?: short.toSaved()
        viewModelScope.launch { playlists.add(Playlist.LIKED_ID, saved) }
    }

    fun toggleSubscription(videoId: String) {
        val channel = _loaded.value.details[videoId]?.channel ?: return
        val channelId = channel.id ?: return
        viewModelScope.launch {
            if (subscriptions.isSubscribed(channelId).first()) {
                subscriptions.unsubscribe(channelId)
            } else {
                subscriptions.subscribe(ChannelToFollow(channelId, channel.name, channel.avatars.firstOrNull()?.url))
            }
        }
    }

    fun openComments(videoId: String) = commentsLoader.open(videoId)
    fun loadMoreComments() = commentsLoader.loadMore()
    fun loadReplies(comment: Comment) = commentsLoader.loadReplies(comment)

    override fun onCleared() {
        players.onError = null
        players.release()
    }

    /** The feed may not name the channel; by the time it's hidden, the Short's details do. */
    private fun VideoSummary.withDetails(): VideoSummary =
        if (channelId != null) this else copy(channelId = _loaded.value.details[id]?.channel?.id)

    private suspend fun <T> quietly(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private fun placeholder(videoId: String) = VideoSummary(
        id = videoId,
        title = "",
        channelName = null,
        channelId = null,
        thumbnails = listOf(Thumbnail("https://i.ytimg.com/vi/$videoId/frame0.jpg", 720, 1280)),
        durationSeconds = null,
        viewCount = null,
        uploadedText = null,
        isShort = true,
        isLive = false,
        isChannelVerified = false,
    )

    private companion object {
        const val LOAD_MORE_BEFORE_END = 5
    }
}

/** Saved-state key of the Short to start with. */
internal const val VIDEO_ID_ARG = "videoId"
