package com.utube.feature.musichome.explore

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.utube.core.extractor.music.BrowseTarget
import com.utube.core.extractor.music.ExplorePage
import com.utube.core.extractor.music.MusicExtractor
import com.utube.core.extractor.music.MusicItem
import com.utube.core.extractor.music.MusicMood
import com.utube.core.extractor.music.ShelvesPage
import com.utube.core.player.music.MusicController
import com.utube.core.player.music.toTrack
import com.utube.core.ui.component.ErrorState
import com.utube.core.ui.component.LoadingState
import com.utube.core.ui.component.MessageState
import com.utube.core.ui.music.LocalMusicNavigator
import com.utube.core.ui.music.MusicShelf
import com.utube.core.ui.music.MusicTile
import com.utube.core.ui.music.ShelfHeader
import com.utube.core.ui.music.rememberItemClick
import com.utube.feature.musichome.R
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A page being loaded: [page] stays up while it's refreshed. */
data class LoadState<T>(val page: T? = null, val isLoading: Boolean = true, val error: Throwable? = null)

/** Loads one page, with retry and pull to refresh; a song tapped on it starts its radio. */
abstract class MusicPageViewModel<T>(private val player: MusicController) : ViewModel() {
    private val _state = MutableStateFlow(LoadState<T>())
    val state: StateFlow<LoadState<T>> = _state.asStateFlow()
    private var job: Job? = null

    protected abstract suspend fun fetch(): T

    fun load() {
        job?.cancel()
        _state.update { it.copy(isLoading = true, error = null) }
        job = viewModelScope.launch {
            try {
                _state.value = LoadState(fetch(), isLoading = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    fun play(song: MusicItem.Song) = player.startRadio(song.toTrack())
}

@HiltViewModel
class MusicExploreViewModel @Inject constructor(private val music: MusicExtractor, player: MusicController) :
    MusicPageViewModel<ExplorePage>(player) {

    init {
        load()
    }

    override suspend fun fetch() = music.explore()
}

@HiltViewModel
class MusicShelvesViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val music: MusicExtractor,
    player: MusicController,
) : MusicPageViewModel<ShelvesPage>(player) {

    private val target = BrowseTarget(checkNotNull(savedStateHandle["browseId"]) { "Shelves without an id" }, savedStateHandle["params"])

    /** Known before the page is. */
    val title: String? = savedStateHandle["title"]

    init {
        load()
    }

    override suspend fun fetch() = music.shelves(target)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> PageContent(viewModel: MusicPageViewModel<T>, modifier: Modifier, content: @Composable (T) -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val page = state.page
    val error = state.error
    when {
        page != null -> PullToRefreshBox(isRefreshing = state.isLoading, onRefresh = viewModel::load, modifier = modifier.fillMaxSize()) { content(page) }
        error != null -> ErrorState(error, onRetry = viewModel::load, modifier = modifier)
        else -> LoadingState(modifier)
    }
}

/** The Explore tab: new releases, charts, moods and genres, and what's trending. */
@Composable
internal fun MusicExploreScreen(modifier: Modifier = Modifier, viewModel: MusicExploreViewModel = hiltViewModel()) {
    val onItemClick = rememberItemClick(viewModel::play)
    val navigator = LocalMusicNavigator.current
    PageContent(viewModel, modifier) { page ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    page.links.forEach { link ->
                        LinkButton(link.title, link.target, Modifier.weight(1f)) { navigator?.openMore(link.target) }
                    }
                }
            }
            if (page.moods.isNotEmpty()) {
                item {
                    ShelfHeader(stringResource(R.string.feature_music_explore_moods))
                    Moods(page.moods, onClick = { navigator?.openMore(it.target) })
                }
            }
            items(page.sections) { section -> MusicShelf(section, onItemClick) }
        }
    }
}

@Composable
private fun LinkButton(title: String, target: BrowseTarget, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = modifier.height(56.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp)) {
            Icon(
                if (target.browseId == "FEmusic_charts") Icons.AutoMirrored.Outlined.TrendingUp else Icons.Outlined.NewReleases,
                contentDescription = null,
            )
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
    }
}

/** Moods and genres, each with its stripe of color, in rows of a swipeable grid. */
@Composable
private fun Moods(moods: List<MusicMood>, onClick: (MusicMood) -> Unit) {
    LazyHorizontalGrid(
        rows = GridCells.Fixed(MOOD_ROWS),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.height((48 * MOOD_ROWS + 8 * (MOOD_ROWS - 1)).dp),
    ) {
        items(moods) { mood ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .width(168.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { onClick(mood) },
            ) {
                Box(
                    Modifier
                        .width(6.dp)
                        .fillMaxHeight()
                        .background(mood.color?.let { Color(it) } ?: MaterialTheme.colorScheme.primary),
                )
                Text(
                    mood.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        }
    }
}

/** Any other page of shelves: a mood, charts, new releases, all of an artist's albums. */
@Composable
internal fun MusicShelvesScreen(modifier: Modifier = Modifier, viewModel: MusicShelvesViewModel = hiltViewModel()) {
    val onItemClick = rememberItemClick(viewModel::play)
    PageContent(viewModel, modifier) { page ->
        val title = page.title ?: viewModel.title
        val only = page.sections.singleOrNull()
        when {
            page.sections.isEmpty() -> MessageState(stringResource(R.string.feature_music_home_empty), icon = Icons.Outlined.MusicNote)
            // One long shelf is better browsed as a grid than sideways.
            only != null && !only.isSongList -> LazyVerticalGrid(
                columns = GridCells.Adaptive(150.dp),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                (title ?: only.title)?.let { text -> item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) { PageTitle(text) } }
                items(only.items) { item -> MusicTile(item, onClick = { onItemClick(item) }) }
            }
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                if (title != null) item { PageTitle(title, Modifier.padding(horizontal = 16.dp)) }
                items(page.sections) { section -> MusicShelf(section, onItemClick) }
            }
        }
    }
}

@Composable
private fun PageTitle(title: String, modifier: Modifier = Modifier) {
    Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, modifier = modifier)
}

private const val MOOD_ROWS = 4
