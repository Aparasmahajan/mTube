package com.utube.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.utube.core.data.model.AccountsState
import com.utube.core.data.repository.AccountRepository
import com.utube.core.data.repository.FeedMemoryRepository
import com.utube.core.data.repository.FeedRepository
import com.utube.core.data.repository.RecommendationRepository
import com.utube.core.data.repository.ShortsRepository
import com.utube.core.extractor.model.FeedKind
import com.utube.core.extractor.model.PageToken
import com.utube.core.extractor.model.VideoPage
import com.utube.core.extractor.model.VideoSummary
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A chip on the home screen. */
sealed interface HomeFeed {
    /** The signed-in profile's own YouTube home feed (unofficial, opt-in). */
    data class Personal(val profileKey: String, val label: String) : HomeFeed

    /** Recommendations computed on the device, no account needed. */
    data object ForYou : HomeFeed

    data class Public(val kind: FeedKind) : HomeFeed
}

/**
 * Public feeds after "For you". YouTube's general Trending page is gone (2025) and the Music and
 * Movies charts currently come back empty, so they're left out until they return.
 */
internal val PUBLIC_FEEDS = listOf(FeedKind.GAMING, FeedKind.LIVE, FeedKind.PODCASTS).map(HomeFeed::Public)

internal val DEFAULT_FEEDS: List<HomeFeed> = listOf(HomeFeed.ForYou) + PUBLIC_FEEDS

data class HomeUiState(
    val feeds: List<HomeFeed> = DEFAULT_FEEDS,
    val selected: HomeFeed = DEFAULT_FEEDS.first(),
    /** Content per feed, kept while switching chips. */
    val contents: Map<HomeFeed, FeedContent> = emptyMap(),
    val isRefreshing: Boolean = false,
    /** For the Shorts shelves between videos; empty until they load. */
    val shorts: List<VideoSummary> = emptyList(),
) {
    val content: FeedContent get() = contents[selected] ?: FeedContent.Loading
}

sealed interface FeedContent {
    data object Loading : FeedContent
    data class Error(val error: Throwable) : FeedContent
    data class Loaded(
        val videos: List<VideoSummary>,
        val nextPage: PageToken?,
        val isLoadingMore: Boolean = false,
        val loadMoreError: Throwable? = null,
        /** Whether scrolling to the end loads more; the local feed goes on without a page token. */
        val hasMore: Boolean = nextPage != null,
    ) : FeedContent
}

/**
 * The home chips: the active YouTube profile's feed first when one is signed in, then the local
 * "For you" feed, then public feeds. Nothing loads until the account state is known, so a
 * signed-in user starts on their own feed without a wasted "For you" computation.
 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val feeds: FeedRepository,
    private val recommendations: RecommendationRepository,
    private val accounts: AccountRepository,
    private val shortsFeed: ShortsRepository,
    private val memory: FeedMemoryRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private val jobs = mutableMapOf<HomeFeed, Job>()
    private var shortsJob: Job? = null
    private var started = false

    /** Already remembered as shown since the last load, so scrolling back doesn't write again. */
    private val markedShown = mutableSetOf<String>()

    init {
        viewModelScope.launch {
            accounts.state.map(AccountsState::personalFeed).distinctUntilChanged().collect { onPersonalFeed(it) }
        }
        // "Not interested" and "Don't recommend channel" take effect at once, in every feed.
        viewModelScope.launch {
            memory.hidden.collect { hidden ->
                _uiState.update { state ->
                    state.copy(
                        shorts = state.shorts.filter(hidden::allows),
                        contents = state.contents.mapValues { (_, content) ->
                            if (content is FeedContent.Loaded) content.copy(videos = content.videos.filter(hidden::allows)) else content
                        },
                    )
                }
            }
        }
        loadShorts(refresh = false)
    }

    fun select(feed: HomeFeed) {
        if (feed !in _uiState.value.feeds) return
        _uiState.update { it.copy(selected = feed) }
        val content = _uiState.value.contents[feed]
        if (content == null || content is FeedContent.Error) load(feed)
    }

    fun refresh() {
        load(_uiState.value.selected, isRefresh = true)
        loadShorts(refresh = true)
    }

    /** These videos were on screen: the next refresh, or visit, offers others. */
    fun onShown(videoIds: List<String>) {
        val new = videoIds.filter(markedShown::add)
        if (new.isEmpty()) return
        viewModelScope.launch { memory.markShown(new) }
    }

    /** The shelves are an extra: without Shorts, or on a failure, Home just has none. */
    private fun loadShorts(refresh: Boolean) {
        shortsJob?.cancel()
        shortsJob = viewModelScope.launch {
            val found = try {
                shortsFeed.feed(refresh)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@launch
            }
            // A card needs a title; Shorts that come without one still play in the Shorts tab.
            _uiState.update { state -> state.copy(shorts = found.filter { it.title.isNotBlank() }) }
        }
    }

    fun loadMore() {
        val feed = _uiState.value.selected
        val content = _uiState.value.contents[feed] as? FeedContent.Loaded ?: return
        if (!content.hasMore || content.isLoadingMore || jobs[feed]?.isActive == true) return

        setContent(feed, content.copy(isLoadingMore = true, loadMoreError = null))
        jobs[feed] = viewModelScope.launch {
            val next = try {
                fetchMore(feed, content)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateLoaded(feed) { it.copy(isLoadingMore = false, loadMoreError = e) }
                return@launch
            }
            updateLoaded(feed) {
                // Feeds can repeat items across pages; list keys must stay unique.
                it.copy(videos = (it.videos + next.videos).distinctBy(VideoSummary::id), nextPage = next.nextPage, isLoadingMore = false, hasMore = next.hasMore)
            }
        }
    }

    /** The active profile changed (signed in, switched, signed out): rebuild the chips. */
    private fun onPersonalFeed(personal: HomeFeed.Personal?) {
        val feeds = listOfNotNull(personal) + DEFAULT_FEEDS
        val previous = _uiState.value
        val stale = previous.feeds.filterIsInstance<HomeFeed.Personal>().filter { it != personal }
        stale.forEach { jobs.remove(it)?.cancel() }
        val selected = when {
            !started -> feeds.first()
            // A newly activated profile takes the first chip and is shown right away.
            personal != null && personal !in previous.feeds -> personal
            previous.selected in feeds -> previous.selected
            else -> feeds.first()
        }
        _uiState.update { it.copy(feeds = feeds, contents = it.contents - stale.toSet()) }
        started = true
        select(selected)
        if (personal != null) syncSubscriptions()
    }

    /**
     * A signed-in profile's YouTube subscriptions go into the Subscriptions tab, once per app run
     * per profile. Quietly: a failure leaves the list as it was.
     */
    private fun syncSubscriptions() {
        viewModelScope.launch {
            try {
                accounts.syncSubscriptionsIfDue()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Settings → Sync subscriptions shows the error when run by hand.
            }
        }
    }

    private fun load(feed: HomeFeed, isRefresh: Boolean = false) {
        jobs[feed]?.cancel()
        if (isRefresh) _uiState.update { it.copy(isRefreshing = true) } else setContent(feed, FeedContent.Loading)
        markedShown.clear()
        jobs[feed] = viewModelScope.launch {
            val content = try {
                fetch(feed, isRefresh)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                FeedContent.Error(e)
            }
            setContent(feed, content)
            if (isRefresh) _uiState.update { it.copy(isRefreshing = false) }
        }
    }

    private suspend fun fetch(feed: HomeFeed, isRefresh: Boolean): FeedContent.Loaded = when (feed) {
        is HomeFeed.Personal -> accounts.personalFeed().withoutRepeats(MIN_PERSONAL)
        HomeFeed.ForYou -> {
            val videos = recommendations.forYou(refresh = isRefresh)
            FeedContent.Loaded(videos.distinctBy(VideoSummary::id), nextPage = null, hasMore = videos.isNotEmpty())
        }
        // Charts are the same for everyone: what was seen moves to the end instead of going away.
        is HomeFeed.Public -> feeds.feed(feed.kind).withoutRepeats(Int.MAX_VALUE)
    }

    private suspend fun fetchMore(feed: HomeFeed, content: FeedContent.Loaded): FeedContent.Loaded = when (feed) {
        is HomeFeed.Personal -> nextNewPage(content) { accounts.personalFeedMore(it).withoutRepeats(0) }
        HomeFeed.ForYou -> {
            val listed = content.videos.map(VideoSummary::id)
            val more = recommendations.forYouMore(listed)
            FeedContent.Loaded(more, nextPage = null, hasMore = more.isNotEmpty())
        }
        is HomeFeed.Public -> nextNewPage(content) { feeds.feedMore(it).withoutRepeats(Int.MAX_VALUE) }
    }

    /** Pages can hold nothing but repeats; go on to one with something new, within reason. */
    private suspend fun nextNewPage(
        content: FeedContent.Loaded,
        fetch: suspend (PageToken) -> FeedContent.Loaded,
    ): FeedContent.Loaded {
        val listed = content.videos.mapTo(mutableSetOf(), VideoSummary::id)
        var token = content.nextPage
        repeat(MAX_EMPTY_PAGES) {
            val page = fetch(token ?: return END)
            if (page.videos.any { it.id !in listed }) return page
            token = page.nextPage
        }
        return END
    }

    /** Leaves out what was hidden or shown lately (keeping at least [minimum]) and Shorts, which have shelves. */
    private suspend fun VideoPage.withoutRepeats(minimum: Int): FeedContent.Loaded {
        val videos = items.distinctBy(VideoSummary::id).filterNot(VideoSummary::isShort)
        return FeedContent.Loaded(memory.snapshot().freshFirst(videos, minimum), nextPage)
    }

    private fun setContent(feed: HomeFeed, content: FeedContent) =
        _uiState.update { it.copy(contents = it.contents + (feed to content)) }

    private fun updateLoaded(feed: HomeFeed, transform: (FeedContent.Loaded) -> FeedContent.Loaded) =
        _uiState.update { state ->
            val current = state.contents[feed] as? FeedContent.Loaded ?: return@update state
            state.copy(contents = state.contents + (feed to transform(current)))
        }
}

private const val MIN_PERSONAL = 8
private const val MAX_EMPTY_PAGES = 3
private val END = FeedContent.Loaded(emptyList(), nextPage = null)

private fun AccountsState.personalFeed(): HomeFeed.Personal? = active?.let { HomeFeed.Personal(it.key, it.name) }
