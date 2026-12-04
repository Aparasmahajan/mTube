package com.utube.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.utube.core.data.model.AccountsState
import com.utube.core.data.repository.AccountRepository
import com.utube.core.data.repository.FeedRepository
import com.utube.core.data.repository.RecommendationRepository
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
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private val jobs = mutableMapOf<HomeFeed, Job>()
    private var started = false

    init {
        viewModelScope.launch {
            accounts.state.map(AccountsState::personalFeed).distinctUntilChanged().collect { onPersonalFeed(it) }
        }
    }

    fun select(feed: HomeFeed) {
        if (feed !in _uiState.value.feeds) return
        _uiState.update { it.copy(selected = feed) }
        val content = _uiState.value.contents[feed]
        if (content == null || content is FeedContent.Error) load(feed)
    }

    fun refresh() = load(_uiState.value.selected, isRefresh = true)

    fun loadMore() {
        val feed = _uiState.value.selected
        val content = _uiState.value.contents[feed] as? FeedContent.Loaded ?: return
        val token = content.nextPage ?: return
        if (content.isLoadingMore || jobs[feed]?.isActive == true) return

        setContent(feed, content.copy(isLoadingMore = true, loadMoreError = null))
        jobs[feed] = viewModelScope.launch {
            val next = try {
                fetchMore(feed, token)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateLoaded(feed) { it.copy(isLoadingMore = false, loadMoreError = e) }
                return@launch
            }
            updateLoaded(feed) {
                // Feeds can repeat items across pages; list keys must stay unique.
                it.copy(videos = (it.videos + next.items).distinctBy(VideoSummary::id), nextPage = next.nextPage, isLoadingMore = false)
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
        jobs[feed] = viewModelScope.launch {
            val content = try {
                val page = fetch(feed, isRefresh)
                FeedContent.Loaded(page.items.distinctBy(VideoSummary::id), page.nextPage)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                FeedContent.Error(e)
            }
            setContent(feed, content)
            if (isRefresh) _uiState.update { it.copy(isRefreshing = false) }
        }
    }

    private suspend fun fetch(feed: HomeFeed, isRefresh: Boolean): VideoPage = when (feed) {
        is HomeFeed.Personal -> accounts.personalFeed()
        HomeFeed.ForYou -> VideoPage(recommendations.forYou(refresh = isRefresh), nextPage = null)
        is HomeFeed.Public -> feeds.feed(feed.kind)
    }

    private suspend fun fetchMore(feed: HomeFeed, token: PageToken): VideoPage = when (feed) {
        is HomeFeed.Personal -> accounts.personalFeedMore(token)
        HomeFeed.ForYou -> VideoPage(emptyList(), null)
        is HomeFeed.Public -> feeds.feedMore(token)
    }

    private fun setContent(feed: HomeFeed, content: FeedContent) =
        _uiState.update { it.copy(contents = it.contents + (feed to content)) }

    private fun updateLoaded(feed: HomeFeed, transform: (FeedContent.Loaded) -> FeedContent.Loaded) =
        _uiState.update { state ->
            val current = state.contents[feed] as? FeedContent.Loaded ?: return@update state
            state.copy(contents = state.contents + (feed to transform(current)))
        }
}

private fun AccountsState.personalFeed(): HomeFeed.Personal? = active?.let { HomeFeed.Personal(it.key, it.name) }
