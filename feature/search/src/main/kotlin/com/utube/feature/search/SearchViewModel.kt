package com.utube.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.utube.core.data.repository.SearchRepository
import com.utube.core.extractor.model.PageToken
import com.utube.core.extractor.model.SearchFilter
import com.utube.core.extractor.model.SearchItem
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchUiState(
    /** The query the results belong to; null before the first search. */
    val submittedQuery: String? = null,
    val filter: SearchFilter = SearchFilter.ALL,
    val results: SearchResults = SearchResults.Idle,
)

sealed interface SearchResults {
    data object Idle : SearchResults
    data object Loading : SearchResults
    data class Error(val error: Throwable) : SearchResults
    data class Loaded(
        val items: List<SearchItem>,
        val nextPage: PageToken?,
        /** "Did you mean …" text, or what YouTube searched for instead when [isCorrected]. */
        val suggestion: String?,
        val isCorrected: Boolean,
        val isLoadingMore: Boolean = false,
        val loadMoreError: Throwable? = null,
    ) : SearchResults
}

@OptIn(FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val repository: SearchRepository,
) : ViewModel() {

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    /** Autocomplete for the text being typed. Failures just mean no suggestions. */
    val suggestions: StateFlow<List<String>> = _query
        .debounce(SUGGESTION_DEBOUNCE_MS)
        .distinctUntilChanged()
        .mapLatest { query ->
            if (query.isBlank()) {
                emptyList()
            } else {
                try {
                    repository.suggestions(query)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emptyList()
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var job: Job? = null

    fun onQueryChange(query: String) {
        _query.value = query
    }

    fun search(query: String = _query.value) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        _query.value = trimmed
        _uiState.update { it.copy(submittedQuery = trimmed) }
        runSearch()
    }

    fun setFilter(filter: SearchFilter) {
        if (filter == _uiState.value.filter) return
        _uiState.update { it.copy(filter = filter) }
        if (_uiState.value.submittedQuery != null) runSearch()
    }

    fun retry() = runSearch()

    fun loadMore() {
        val results = _uiState.value.results as? SearchResults.Loaded ?: return
        val token = results.nextPage ?: return
        if (results.isLoadingMore) return

        setResults(results.copy(isLoadingMore = true, loadMoreError = null))
        job = viewModelScope.launch {
            val page = try {
                repository.searchMore(token)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateLoaded { it.copy(isLoadingMore = false, loadMoreError = e) }
                return@launch
            }
            updateLoaded {
                it.copy(items = (it.items + page.items).distinctBy(SearchItem::key), nextPage = page.nextPage, isLoadingMore = false)
            }
        }
    }

    private fun runSearch() {
        val query = _uiState.value.submittedQuery ?: return
        val filter = _uiState.value.filter
        job?.cancel()
        setResults(SearchResults.Loading)
        job = viewModelScope.launch {
            val results = try {
                val page = repository.search(query, filter)
                SearchResults.Loaded(page.items.distinctBy(SearchItem::key), page.nextPage, page.suggestion, page.isCorrected)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SearchResults.Error(e)
            }
            setResults(results)
        }
    }

    private fun setResults(results: SearchResults) = _uiState.update { it.copy(results = results) }

    private fun updateLoaded(transform: (SearchResults.Loaded) -> SearchResults.Loaded) = _uiState.update { state ->
        val loaded = state.results as? SearchResults.Loaded ?: return@update state
        state.copy(results = transform(loaded))
    }

    private companion object {
        const val SUGGESTION_DEBOUNCE_MS = 250L
    }
}

/** Unique across item types, for list keys. */
internal val SearchItem.key: String
    get() = when (this) {
        is SearchItem.Video -> "v:${video.id}"
        is SearchItem.Channel -> "c:${channel.id}"
        is SearchItem.Playlist -> "p:${playlist.id}"
    }
