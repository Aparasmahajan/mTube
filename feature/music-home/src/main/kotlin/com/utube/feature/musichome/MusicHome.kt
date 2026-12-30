package com.utube.feature.musichome

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.utube.core.data.model.MusicPicks
import com.utube.core.data.repository.AccountRepository
import com.utube.core.data.repository.MusicPicksRepository
import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.music.MusicChip
import com.utube.core.extractor.music.MusicExtractor
import com.utube.core.extractor.music.MusicItem
import com.utube.core.extractor.music.MusicSection
import com.utube.core.player.music.MusicController
import com.utube.core.player.music.toTrack
import com.utube.core.ui.component.CategoryChip
import com.utube.core.ui.component.ErrorState
import com.utube.core.ui.component.LoadingState
import com.utube.core.ui.component.MessageState
import com.utube.core.ui.component.OnNearEnd
import com.utube.core.ui.component.PagingFooter
import com.utube.core.ui.format.userMessage
import com.utube.core.ui.music.MusicShelf
import com.utube.core.ui.music.MusicTiles
import com.utube.core.ui.music.rememberItemClick
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

sealed interface MusicHomeUiState {
    data object Loading : MusicHomeUiState
    data class Error(val error: Throwable) : MusicHomeUiState
    data class Ready(
        val sections: List<MusicSection>,
        val continuation: String?,
        val isRefreshing: Boolean = false,
        val isLoadingMore: Boolean = false,
        val moreError: Throwable? = null,
        val chips: List<MusicChip> = emptyList(),
        /** Title of the mood Home is narrowed down to; null for everything. */
        val mood: String? = null,
        val picks: MusicPicks = MusicPicks(),
        /** The shelves of another mood are on their way. */
        val isSwitching: Boolean = false,
        /** The shelves are the signed-in profile's own. */
        val isPersonal: Boolean = false,
        /** YouTube no longer accepts the active profile's sign-in, so these are a visitor's shelves. */
        val isSignInExpired: Boolean = false,
    ) : MusicHomeUiState
}

/**
 * YouTube Music's Home: the active profile's own when one is signed in, otherwise a visitor's under
 * the shelves made from what's played here. Nothing loads until it's known whose it is.
 */
@HiltViewModel
class MusicHomeViewModel @Inject constructor(
    private val music: MusicExtractor,
    private val player: MusicController,
    private val picks: MusicPicksRepository,
    private val accounts: AccountRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow<MusicHomeUiState>(MusicHomeUiState.Loading)
    val uiState: StateFlow<MusicHomeUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var mood: MusicChip? = null

    /** The profile Home was last loaded for. */
    private var profileKey: String? = null
    private var started = false

    init {
        viewModelScope.launch { accounts.state.collect { onProfile(it.active?.key) } }
    }

    /** Signed in, switched or signed out: Home starts over as that profile, and its moods may differ. */
    private fun onProfile(key: String?) {
        // Signing in again after it expired keeps the key.
        val renewed = (_uiState.value as? MusicHomeUiState.Ready)?.isSignInExpired == true
        if (started && key == profileKey && !renewed) return
        started = true
        profileKey = key
        mood = null
        retry()
    }

    fun retry() {
        _uiState.value = MusicHomeUiState.Loading
        load(refreshing = false)
    }

    fun refresh() {
        _uiState.update { (it as? MusicHomeUiState.Ready)?.copy(isRefreshing = true) ?: it }
        load(refreshing = true)
    }

    /** Narrows Home down to [chip]'s mood, or back to everything when it was the one chosen. */
    fun selectMood(chip: MusicChip) {
        mood = chip.takeIf { it.title != mood?.title }
        _uiState.update { (it as? MusicHomeUiState.Ready)?.copy(mood = mood?.title, isSwitching = true) ?: it }
        load(refreshing = false)
    }

    private fun load(refreshing: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val chosen = mood
            val known = (_uiState.value as? MusicHomeUiState.Ready)?.chips.orEmpty()
            _uiState.value = try {
                coroutineScope {
                    val personal = async { if (chosen == null) personalShelves() else MusicPicks() }
                    val page = music.home(chosen?.params)
                    MusicHomeUiState.Ready(
                        page.sections,
                        page.continuation,
                        chips = page.chips.ifEmpty { known },
                        mood = chosen?.title,
                        picks = personal.await(),
                        isPersonal = profileKey != null && !page.isSignInExpired,
                        isSignInExpired = page.isSignInExpired,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val current = _uiState.value
                if (refreshing && current is MusicHomeUiState.Ready) current.copy(isRefreshing = false) else MusicHomeUiState.Error(e)
            }
        }
    }

    /** Home doesn't wait long for these: without them it's YouTube Music's own shelves. */
    private suspend fun personalShelves(): MusicPicks = try {
        withTimeoutOrNull(PICKS_TIMEOUT_MS) { picks.picks() } ?: MusicPicks()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        MusicPicks()
    }

    /** Home continues with more shelves as you scroll, like YouTube Music's. */
    fun loadMore() {
        val state = _uiState.value as? MusicHomeUiState.Ready ?: return
        val continuation = state.continuation ?: return
        if (state.isLoadingMore || state.isRefreshing || loadJob?.isActive == true) return
        _uiState.value = state.copy(isLoadingMore = true, moreError = null)
        loadJob = viewModelScope.launch {
            try {
                val page = music.homeMore(continuation)
                _uiState.update { current ->
                    (current as? MusicHomeUiState.Ready)?.copy(
                        sections = current.sections + page.sections,
                        continuation = page.continuation,
                        isLoadingMore = false,
                    ) ?: current
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { (it as? MusicHomeUiState.Ready)?.copy(isLoadingMore = false, moreError = e) ?: it }
            }
        }
    }

    /** A song tapped on Home plays with its radio, as in YouTube Music. */
    fun play(song: MusicItem.Song) = player.startRadio(song.toTrack())

    private companion object {
        const val PICKS_TIMEOUT_MS = 6_000L
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MusicHomeScreen(
    onSignInExpired: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MusicHomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val onItemClick = rememberItemClick(viewModel::play)
    when (val current = state) {
        MusicHomeUiState.Loading -> LoadingState(modifier)
        is MusicHomeUiState.Error -> ErrorState(current.error, onRetry = viewModel::retry, modifier = modifier)
        is MusicHomeUiState.Ready -> PullToRefreshBox(
            isRefreshing = current.isRefreshing,
            onRefresh = viewModel::refresh,
            modifier = modifier.fillMaxSize(),
        ) {
            if (current.sections.isEmpty() && current.chips.isEmpty()) {
                MessageState(stringResource(R.string.feature_music_home_empty), icon = Icons.Outlined.MusicNote, onRetry = viewModel::retry)
                return@PullToRefreshBox
            }
            val listState = rememberLazyListState()
            // The account's Home has shelves of the same names, so ours say where they're from.
            val quickPicks = stringResource(if (current.isPersonal) R.string.feature_music_home_quick_picks_local else R.string.feature_music_home_quick_picks)
            val listenAgain = stringResource(if (current.isPersonal) R.string.feature_music_home_listen_again_local else R.string.feature_music_home_listen_again)
            val accountShelves = if (current.isPersonal) ACCOUNT_SHELVES_FIRST else 0
            LaunchedEffect(current.mood) { listState.scrollToItem(0) }
            listState.OnNearEnd(threshold = 2, onNearEnd = viewModel::loadMore)
            LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 16.dp)) {
                if (current.chips.isNotEmpty()) item(key = "chips") { MoodChips(current, viewModel::selectMood) }
                if (current.isSwitching) {
                    item(key = "switching") { LoadingState(Modifier.fillParentMaxHeight(0.6f)) }
                    return@LazyColumn
                }
                if (current.isSignInExpired) item(key = "expired") { SignInExpired(onSignInExpired) }
                if (current.picks.speedDial.isNotEmpty()) item(key = "dial") { SpeedDial(current.picks.speedDial, onItemClick) }
                shelves(current.sections.take(accountShelves), onItemClick)
                if (current.picks.quickPicks.isNotEmpty()) {
                    item(key = "picks") { MusicShelf(MusicSection(quickPicks, current.picks.quickPicks), onItemClick = onItemClick) }
                }
                if (current.picks.listenAgain.isNotEmpty()) {
                    item(key = "again") { MusicTiles(listenAgain, current.picks.listenAgain, onItemClick) }
                }
                shelves(current.sections.drop(accountShelves), onItemClick)
                if (current.sections.isEmpty()) item { MessageState(stringResource(R.string.feature_music_home_empty), icon = Icons.Outlined.MusicNote) }
                if (current.continuation != null || current.moreError != null) {
                    item {
                        PagingFooter(isLoading = current.isLoadingMore, error = current.moreError, onRetry = viewModel::loadMore)
                    }
                }
            }
        }
    }
}

private fun LazyListScope.shelves(sections: List<MusicSection>, onItemClick: (MusicItem) -> Unit) =
    items(sections) { section -> MusicShelf(section, onItemClick = onItemClick) }

@Composable
private fun SignInExpired(onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(ExtractorException.SignedOut().userMessage()) },
        leadingContent = { Icon(Icons.Outlined.AccountCircle, contentDescription = null) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

/** Signed in, this many of the account's shelves come before the ones made on the phone. */
private const val ACCOUNT_SHELVES_FIRST = 2

@Composable
private fun MoodChips(state: MusicHomeUiState.Ready, onSelect: (MusicChip) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
        items(state.chips, key = { it.title }) { chip ->
            CategoryChip(chip.title, selected = chip.title == state.mood, onClick = { onSelect(chip) }, modifier = Modifier.padding(end = 8.dp))
        }
    }
}
