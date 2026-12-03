package com.utube.feature.musichome

import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.music.MusicHomePage
import com.utube.core.extractor.music.MusicSearchFilter
import com.utube.core.extractor.music.MusicSearchPage
import com.utube.core.extractor.music.MusicSection
import com.utube.core.testing.FakeMusicController
import com.utube.core.testing.FakeMusicExtractor
import com.utube.core.testing.MainDispatcherRule
import com.utube.core.testing.testSong
import com.utube.feature.musichome.search.MusicSearchViewModel
import com.utube.feature.musichome.search.SearchResults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class MusicHomeViewModelsTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val music = FakeMusicExtractor()
    private val player = FakeMusicController()

    @Test
    fun home_loadsAndAppendsMoreShelves() {
        music.homePage = MusicHomePage(listOf(MusicSection("Quick picks", listOf(testSong()))), continuation = "next")
        music.homeMorePage = MusicHomePage(listOf(MusicSection("Mixed for you", listOf(testSong("song0000002")))), continuation = null)
        val viewModel = MusicHomeViewModel(music, player)

        viewModel.loadMore()

        val state = viewModel.uiState.value as MusicHomeUiState.Ready
        assertEquals(listOf("Quick picks", "Mixed for you"), state.sections.map { it.title })
        assertEquals(null, state.continuation)
    }

    @Test
    fun home_errorThenRetry() {
        music.error = ExtractorException.Network("offline")
        val viewModel = MusicHomeViewModel(music, player)
        assertTrue(viewModel.uiState.value is MusicHomeUiState.Error)

        music.error = null
        viewModel.retry()

        assertTrue(viewModel.uiState.value is MusicHomeUiState.Ready)
    }

    @Test
    fun tappingASong_startsItsRadio() {
        val viewModel = MusicHomeViewModel(music, player)

        viewModel.play(testSong("song0000009"))

        assertEquals("song0000009", player.radios.single().videoId)
        assertTrue(player.state.value.isRadio)
    }

    @Test
    fun search_submitThenFilterSearchesAgain() {
        music.searchPages[MusicSearchFilter.ALL] = MusicSearchPage(listOf(MusicSection("Songs", listOf(testSong()))), null)
        music.searchPages[MusicSearchFilter.SONGS] = MusicSearchPage(listOf(MusicSection(null, listOf(testSong()))), "more")
        val viewModel = MusicSearchViewModel(music, player)

        viewModel.onQueryChange("daft punk ")
        viewModel.submit()
        viewModel.setFilter(MusicSearchFilter.SONGS)

        assertEquals(listOf("daft punk" to MusicSearchFilter.ALL, "daft punk" to MusicSearchFilter.SONGS), music.searches)
        val results = viewModel.uiState.value.results as SearchResults.Ready
        assertEquals("more", results.continuation)
    }

    @Test
    fun search_loadMoreAppendsToTheList() {
        music.searchPages[MusicSearchFilter.SONGS] = MusicSearchPage(listOf(MusicSection(null, listOf(testSong("song0000001")))), "more")
        music.searchMorePage = MusicSearchPage(listOf(MusicSection(null, listOf(testSong("song0000002")))), null)
        val viewModel = MusicSearchViewModel(music, player)
        viewModel.setFilter(MusicSearchFilter.SONGS)
        viewModel.submit("q")

        viewModel.loadMore()

        val results = viewModel.uiState.value.results as SearchResults.Ready
        assertEquals(2, results.sections.single().items.size)
        assertEquals(null, results.continuation)
    }
}
