package com.utube.feature.search

import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.model.SearchFilter
import com.utube.core.extractor.model.SearchItem
import com.utube.core.extractor.model.SearchPage
import com.utube.core.testing.FakeSearchRepository
import com.utube.core.testing.MainDispatcherRule
import com.utube.core.testing.nextPageToken
import com.utube.core.testing.testChannelSummary
import com.utube.core.testing.testVideoSummary
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repository = FakeSearchRepository()
    private val viewModel by lazy { SearchViewModel(repository) }

    private fun page(vararg items: SearchItem, more: Boolean = false, suggestion: String? = null) =
        SearchPage(items.toList(), if (more) nextPageToken() else null, suggestion, isCorrected = false)

    private fun video(id: String) = SearchItem.Video(testVideoSummary(id))

    @Test
    fun search_trimsQueryAndShowsResults() {
        repository.pages += page(video("a"), SearchItem.Channel(testChannelSummary()))

        viewModel.search("  cats ")

        assertEquals(listOf("cats" to SearchFilter.ALL), repository.queries)
        val state = viewModel.uiState.value
        assertEquals("cats", state.submittedQuery)
        assertEquals(2, (state.results as SearchResults.Loaded).items.size)
    }

    @Test
    fun blankQuery_isIgnored() {
        viewModel.search("   ")

        assertTrue(repository.queries.isEmpty())
        assertEquals(SearchResults.Idle, viewModel.uiState.value.results)
    }

    @Test
    fun changingFilter_reRunsTheSubmittedQuery() {
        viewModel.search("cats")
        viewModel.setFilter(SearchFilter.CHANNELS)

        assertEquals(listOf("cats" to SearchFilter.ALL, "cats" to SearchFilter.CHANNELS), repository.queries)
    }

    @Test
    fun changingFilterBeforeSearching_doesNotSearch() {
        viewModel.setFilter(SearchFilter.VIDEOS)

        assertTrue(repository.queries.isEmpty())
    }

    @Test
    fun error_thenRetry_recovers() {
        repository.pages += ExtractorException.BotCheck("captcha")
        repository.pages += page(video("a"))

        viewModel.search("cats")
        assertTrue(viewModel.uiState.value.results is SearchResults.Error)

        viewModel.retry()
        assertTrue(viewModel.uiState.value.results is SearchResults.Loaded)
    }

    @Test
    fun loadMore_appendsAndDeduplicates() {
        repository.pages += page(video("a"), video("b"), more = true)
        repository.pages += page(video("b"), video("c"))

        viewModel.search("cats")
        viewModel.loadMore()

        val results = viewModel.uiState.value.results as SearchResults.Loaded
        assertEquals(listOf("v:a", "v:b", "v:c"), results.items.map { it.key })
        assertEquals(null, results.nextPage)
    }

    @Test
    fun suggestions_areDebounced() = runTest {
        repository.suggestionsByQuery["kot"] = listOf("kotlin")
        backgroundScope.launch { viewModel.suggestions.collect {} }

        viewModel.onQueryChange("k")
        advanceTimeBy(100)
        viewModel.onQueryChange("ko")
        advanceTimeBy(100)
        viewModel.onQueryChange("kot")
        advanceTimeBy(300)
        runCurrent()

        assertEquals(listOf("kot"), repository.suggestionQueries)
        assertEquals(listOf("kotlin"), viewModel.suggestions.value)
    }
}
