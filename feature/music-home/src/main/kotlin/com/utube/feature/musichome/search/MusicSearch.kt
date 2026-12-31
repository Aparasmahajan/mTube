package com.utube.feature.musichome.search

import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.utube.core.extractor.music.MusicExtractor
import com.utube.core.extractor.music.MusicItem
import com.utube.core.extractor.music.MusicSearchFilter
import com.utube.core.extractor.music.MusicSection
import com.utube.core.extractor.music.MusicSuggestions
import com.utube.core.player.music.MusicController
import com.utube.core.player.music.toTrack
import com.utube.core.ui.component.CategoryChip
import com.utube.core.ui.component.ErrorState
import com.utube.core.ui.component.LoadingState
import com.utube.core.ui.component.MessageState
import com.utube.core.ui.component.OnNearEnd
import com.utube.core.ui.component.PagingFooter
import com.utube.core.ui.music.MusicItemRow
import com.utube.core.ui.music.ShelfHeader
import com.utube.core.ui.music.rememberItemClick
import com.utube.feature.musichome.R
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface SearchResults {
    data object Loading : SearchResults
    data class Error(val error: Throwable) : SearchResults
    data class Ready(
        val sections: List<MusicSection>,
        val continuation: String?,
        val isLoadingMore: Boolean = false,
        val moreError: Throwable? = null,
    ) : SearchResults
}

data class MusicSearchUiState(
    val query: String = "",
    /** The query results are shown for; null while typing. */
    val submitted: String? = null,
    val filter: MusicSearchFilter = MusicSearchFilter.ALL,
    val suggestions: MusicSuggestions = MusicSuggestions(emptyList(), emptyList()),
    val results: SearchResults? = null,
)

@HiltViewModel
class MusicSearchViewModel @Inject constructor(
    private val music: MusicExtractor,
    private val player: MusicController,
) : ViewModel() {

    private val _uiState = MutableStateFlow(MusicSearchUiState())
    val uiState: StateFlow<MusicSearchUiState> = _uiState.asStateFlow()

    private var suggestJob: Job? = null
    private var searchJob: Job? = null

    fun onQueryChange(query: String) {
        _uiState.update { it.copy(query = query, submitted = null) }
        suggestJob?.cancel()
        if (query.isBlank()) {
            _uiState.update { it.copy(suggestions = MusicSuggestions(emptyList(), emptyList())) }
            return
        }
        suggestJob = viewModelScope.launch {
            delay(SUGGEST_DEBOUNCE_MS)
            val suggestions = try {
                music.suggestions(query)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@launch // suggestions are optional
            }
            _uiState.update { it.copy(suggestions = suggestions) }
        }
    }

    fun submit(query: String = _uiState.value.query) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        suggestJob?.cancel()
        _uiState.update { it.copy(query = trimmed, submitted = trimmed) }
        search()
    }

    fun setFilter(filter: MusicSearchFilter) {
        if (filter == _uiState.value.filter) return
        _uiState.update { it.copy(filter = filter) }
        if (_uiState.value.submitted != null) search()
    }

    /** Back from results returns to editing the query. */
    fun editQuery() = _uiState.update { it.copy(submitted = null) }

    private fun search() {
        val state = _uiState.value
        val query = state.submitted ?: return
        searchJob?.cancel()
        _uiState.update { it.copy(results = SearchResults.Loading) }
        searchJob = viewModelScope.launch {
            val results = try {
                val page = music.search(query, state.filter)
                SearchResults.Ready(page.sections, page.continuation)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SearchResults.Error(e)
            }
            _uiState.update { it.copy(results = results) }
        }
    }

    fun retry() = search()

    fun loadMore() {
        val results = _uiState.value.results as? SearchResults.Ready ?: return
        val continuation = results.continuation ?: return
        if (results.isLoadingMore || searchJob?.isActive == true) return
        setResults(results.copy(isLoadingMore = true, moreError = null))
        searchJob = viewModelScope.launch {
            try {
                val page = music.searchMore(continuation)
                val more = page.sections.flatMap { it.items }
                val first = results.sections.firstOrNull() ?: MusicSection(null, emptyList())
                setResults(
                    results.copy(
                        sections = listOf(first.copy(items = first.items + more)) + results.sections.drop(1),
                        continuation = page.continuation,
                        isLoadingMore = false,
                    ),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setResults(results.copy(isLoadingMore = false, moreError = e))
            }
        }
    }

    private fun setResults(results: SearchResults) = _uiState.update { it.copy(results = results) }

    fun play(song: MusicItem.Song) = player.startRadio(song.toTrack())

    private companion object {
        const val SUGGEST_DEBOUNCE_MS = 200L
    }
}

@Composable
internal fun MusicSearchScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MusicSearchViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    val onItemClick = rememberItemClick(viewModel::play)
    val showingResults = state.submitted != null
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(viewModel::submit)
    }
    val context = LocalContext.current

    LaunchedEffect(Unit) { if (state.submitted == null) focus.requestFocus() }
    BackHandler(enabled = showingResults) { viewModel.editQuery() }

    Column(modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.statusBarsPadding()) {
            IconButton(onClick = { if (showingResults) viewModel.editQuery() else onBack() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.feature_music_search_back))
            }
            TextField(
                value = state.query,
                onValueChange = viewModel::onQueryChange,
                placeholder = { Text(stringResource(R.string.feature_music_search_hint)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    keyboard?.hide()
                    viewModel.submit()
                }),
                trailingIcon = {
                    if (state.query.isNotEmpty()) {
                        IconButton(onClick = {
                            viewModel.onQueryChange("")
                            focus.requestFocus()
                        }) { Icon(Icons.Outlined.Close, stringResource(R.string.feature_music_search_clear)) }
                    } else {
                        IconButton(onClick = {
                            val listen = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH)
                            try {
                                voice.launch(listen)
                            } catch (e: ActivityNotFoundException) {
                                Toast.makeText(context, R.string.feature_music_search_no_voice, Toast.LENGTH_SHORT).show()
                            }
                        }) { Icon(Icons.Outlined.Mic, stringResource(R.string.feature_music_search_voice)) }
                    }
                },
                colors = TextFieldDefaults.colors(
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp, top = 4.dp, bottom = 4.dp)
                    .focusRequester(focus),
            )
        }

        if (!showingResults) {
            Suggestions(
                suggestions = state.suggestions,
                onQuery = { query ->
                    keyboard?.hide()
                    viewModel.submit(query)
                },
                onItemClick = onItemClick,
            )
        } else {
            FilterChips(state.filter, viewModel::setFilter)
            when (val results = state.results) {
                null, SearchResults.Loading -> LoadingState()
                is SearchResults.Error -> ErrorState(results.error, onRetry = viewModel::retry)
                is SearchResults.Ready -> Results(results, state.submitted.orEmpty(), onItemClick, viewModel::loadMore)
            }
        }
    }
}

@Composable
private fun Suggestions(
    suggestions: MusicSuggestions,
    onQuery: (String) -> Unit,
    onItemClick: (MusicItem) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize()) {
        items(suggestions.queries) { query ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onQuery(query) }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Icon(Icons.Outlined.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(query, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 20.dp))
            }
        }
        items(suggestions.items) { item -> MusicItemRow(item, onClick = { onItemClick(item) }) }
    }
}

@Composable
private fun FilterChips(selected: MusicSearchFilter, onSelect: (MusicSearchFilter) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
        items(MusicSearchFilter.entries) { filter ->
            CategoryChip(
                label = stringResource(filter.label),
                selected = filter == selected,
                onClick = { onSelect(filter) },
                modifier = Modifier.padding(end = 8.dp),
            )
        }
    }
}

@Composable
private fun Results(
    results: SearchResults.Ready,
    query: String,
    onItemClick: (MusicItem) -> Unit,
    onLoadMore: () -> Unit,
) {
    if (results.sections.all { it.items.isEmpty() }) {
        MessageState(stringResource(R.string.feature_music_search_no_results, query), icon = Icons.Outlined.SearchOff)
        return
    }
    val listState = rememberLazyListState()
    listState.OnNearEnd(onNearEnd = onLoadMore)
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
        results.sections.forEach { section ->
            section.title?.let { title -> item { ShelfHeader(title) } }
            items(section.items) { item -> MusicItemRow(item, onClick = { onItemClick(item) }) }
        }
        if (results.continuation != null || results.moreError != null) {
            item { PagingFooter(isLoading = results.isLoadingMore, error = results.moreError, onRetry = onLoadMore) }
        }
    }
}

private val MusicSearchFilter.label: Int
    get() = when (this) {
        MusicSearchFilter.ALL -> R.string.feature_music_filter_all
        MusicSearchFilter.SONGS -> R.string.feature_music_filter_songs
        MusicSearchFilter.VIDEOS -> R.string.feature_music_filter_videos
        MusicSearchFilter.ALBUMS -> R.string.feature_music_filter_albums
        MusicSearchFilter.ARTISTS -> R.string.feature_music_filter_artists
        MusicSearchFilter.PLAYLISTS -> R.string.feature_music_filter_playlists
        MusicSearchFilter.PODCASTS -> R.string.feature_music_filter_podcasts
    }
