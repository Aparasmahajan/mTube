package com.utube.feature.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.NorthWest
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utube.core.extractor.model.SearchFilter
import com.utube.core.extractor.model.SearchItem
import com.utube.core.ui.component.CategoryChip
import com.utube.core.ui.component.ChannelListItem
import com.utube.core.ui.component.ErrorState
import com.utube.core.ui.component.LoadingState
import com.utube.core.ui.component.MessageState
import com.utube.core.ui.component.OnNearEnd
import com.utube.core.ui.component.PagingFooter
import com.utube.core.ui.component.PlaylistListItem
import com.utube.core.ui.component.VideoCard
import com.utube.core.ui.theme.UTubeTheme

@Composable
internal fun SearchScreen(
    onBack: () -> Unit,
    onVideoClick: (String) -> Unit,
    onChannelClick: (String) -> Unit,
    onPlaylistClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val suggestions by viewModel.suggestions.collectAsStateWithLifecycle()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    SearchContent(
        query = query,
        suggestions = suggestions,
        state = state,
        onQueryChange = viewModel::onQueryChange,
        onSearch = viewModel::search,
        onFilterChange = viewModel::setFilter,
        onRetry = viewModel::retry,
        onLoadMore = viewModel::loadMore,
        onBack = onBack,
        onVideoClick = onVideoClick,
        onChannelClick = onChannelClick,
        onPlaylistClick = onPlaylistClick,
        modifier = modifier,
    )
}

@Composable
internal fun SearchContent(
    query: String,
    suggestions: List<String>,
    state: SearchUiState,
    onQueryChange: (String) -> Unit,
    onSearch: (String) -> Unit,
    onFilterChange: (SearchFilter) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onBack: () -> Unit,
    onVideoClick: (String) -> Unit,
    onChannelClick: (String) -> Unit,
    onPlaylistClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    var isEditing by rememberSaveable { mutableStateOf(state.submittedQuery == null) }
    val submit = { text: String ->
        onSearch(text)
        focusManager.clearFocus()
    }

    LaunchedEffect(Unit) {
        if (state.submittedQuery == null) focusRequester.requestFocus()
    }

    Column(modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.feature_search_back))
            }
            SearchField(
                query = query,
                onQueryChange = onQueryChange,
                onSearch = { submit(query) },
                onClear = {
                    onQueryChange("")
                    focusRequester.requestFocus()
                },
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester)
                    .onFocusChanged { isEditing = it.isFocused },
            )
        }

        if (isEditing || state.submittedQuery == null) {
            Suggestions(
                suggestions = suggestions,
                onSuggestionClick = submit,
                onSuggestionFill = onQueryChange,
            )
        } else {
            Results(state, onFilterChange, onRetry, onLoadMore, onSearch, onVideoClick, onChannelClick, onPlaylistClick)
        }
    }
}

/** Pill-shaped search input. */
@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
        modifier = modifier,
        decorationBox = { inner ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .height(40.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.extraLarge)
                    .padding(start = 16.dp),
            ) {
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            stringResource(R.string.feature_search_hint),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    inner()
                }
                if (query.isNotEmpty()) {
                    IconButton(onClick = onClear) {
                        Icon(Icons.Outlined.Clear, stringResource(R.string.feature_search_clear))
                    }
                }
            }
        },
    )
}

@Composable
private fun Suggestions(
    suggestions: List<String>,
    onSuggestionClick: (String) -> Unit,
    onSuggestionFill: (String) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize()) {
        items(suggestions.distinct(), key = { it }) { suggestion ->
            ListItem(
                headlineContent = { Text(suggestion) },
                leadingContent = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingContent = {
                    IconButton(onClick = { onSuggestionFill(suggestion) }) {
                        Icon(Icons.Outlined.NorthWest, stringResource(R.string.feature_search_fill, suggestion))
                    }
                },
                modifier = Modifier.clickable { onSuggestionClick(suggestion) },
            )
        }
    }
}

@Composable
private fun Results(
    state: SearchUiState,
    onFilterChange: (SearchFilter) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onSearch: (String) -> Unit,
    onVideoClick: (String) -> Unit,
    onChannelClick: (String) -> Unit,
    onPlaylistClick: (String) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(SearchFilter.entries) { filter ->
                CategoryChip(
                    label = stringResource(filter.labelRes()),
                    selected = filter == state.filter,
                    onClick = { onFilterChange(filter) },
                )
            }
        }

        when (val results = state.results) {
            SearchResults.Idle, SearchResults.Loading -> LoadingState()
            is SearchResults.Error -> ErrorState(results.error, onRetry = onRetry)
            is SearchResults.Loaded -> if (results.items.isEmpty()) {
                MessageState(stringResource(R.string.feature_search_no_results), icon = Icons.Outlined.SearchOff)
            } else {
                ResultList(results, onLoadMore, onSearch, onVideoClick, onChannelClick, onPlaylistClick)
            }
        }
    }
}

@Composable
private fun ResultList(
    results: SearchResults.Loaded,
    onLoadMore: () -> Unit,
    onSearch: (String) -> Unit,
    onVideoClick: (String) -> Unit,
    onChannelClick: (String) -> Unit,
    onPlaylistClick: (String) -> Unit,
) {
    val listState = rememberLazyListState()
    if (results.nextPage != null) listState.OnNearEnd(onNearEnd = onLoadMore)

    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
        results.suggestion?.let { suggestion ->
            item(key = "suggestion") {
                val text = if (results.isCorrected) {
                    stringResource(R.string.feature_search_showing_results_for, suggestion)
                } else {
                    stringResource(R.string.feature_search_did_you_mean, suggestion)
                }
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !results.isCorrected) { onSearch(suggestion) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }
        items(results.items, key = { it.key }) { item ->
            when (item) {
                is SearchItem.Video -> VideoCard(item.video, onClick = { onVideoClick(item.video.id) }, onChannelClick = onChannelClick)
                is SearchItem.Channel -> ChannelListItem(item.channel, onClick = { onChannelClick(item.channel.id) })
                is SearchItem.Playlist -> PlaylistListItem(item.playlist, onClick = { onPlaylistClick(item.playlist.id) })
            }
        }
        if (results.isLoadingMore || results.loadMoreError != null) {
            item(key = "footer") { PagingFooter(results.isLoadingMore, results.loadMoreError, onRetry = onLoadMore) }
        }
    }
}

private fun SearchFilter.labelRes(): Int = when (this) {
    SearchFilter.ALL -> R.string.feature_search_filter_all
    SearchFilter.VIDEOS -> R.string.feature_search_filter_videos
    SearchFilter.CHANNELS -> R.string.feature_search_filter_channels
    SearchFilter.PLAYLISTS -> R.string.feature_search_filter_playlists
}

@Preview(showBackground = true)
@Composable
private fun SearchSuggestionsPreview() {
    UTubeTheme {
        SearchContent(
            query = "kotlin corou",
            suggestions = listOf("kotlin coroutines", "kotlin coroutines tutorial"),
            state = SearchUiState(),
            onQueryChange = {}, onSearch = {}, onFilterChange = {}, onRetry = {}, onLoadMore = {},
            onBack = {}, onVideoClick = {}, onChannelClick = {}, onPlaylistClick = {},
        )
    }
}
