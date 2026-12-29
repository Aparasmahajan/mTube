package com.utube.feature.musichome

import com.utube.core.data.model.MusicPicks
import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.music.MusicChip
import com.utube.core.extractor.music.MusicHomePage
import com.utube.core.extractor.music.MusicSearchFilter
import com.utube.core.extractor.music.MusicSearchPage
import com.utube.core.extractor.music.MusicSection
import com.utube.core.testing.FakeAccountRepository
import com.utube.core.testing.FakeMusicController
import com.utube.core.testing.FakeMusicExtractor
import com.utube.core.testing.FakeMusicPicksRepository
import com.utube.core.testing.MainDispatcherRule
import com.utube.core.testing.testProfile
import com.utube.core.testing.testSong
import com.utube.feature.musichome.search.MusicSearchViewModel
import com.utube.feature.musichome.search.SearchResults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class MusicHomeViewModelsTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val music = FakeMusicExtractor()
    private val player = FakeMusicController()
    private val picks = FakeMusicPicksRepository()
    private val accounts = FakeAccountRepository()

    @Test
    fun home_loadsAndAppendsMoreShelves() {
        music.homePage = MusicHomePage(listOf(MusicSection("Quick picks", listOf(testSong()))), continuation = "next")
        music.homeMorePage = MusicHomePage(listOf(MusicSection("Mixed for you", listOf(testSong("song0000002")))), continuation = null)
        val viewModel = MusicHomeViewModel(music, player, picks, accounts)

        viewModel.loadMore()

        val state = viewModel.uiState.value as MusicHomeUiState.Ready
        assertEquals(listOf("Quick picks", "Mixed for you"), state.sections.map { it.title })
        assertEquals(null, state.continuation)
    }

    @Test
    fun home_startsWithPicks_newOnesOnEachRefresh() {
        picks.picks = MusicPicks(quickPicks = listOf(testSong("song0000005")))
        val viewModel = MusicHomeViewModel(music, player, picks, accounts)
        fun shown() = (viewModel.uiState.value as MusicHomeUiState.Ready).picks.quickPicks.single().videoId
        assertEquals("song0000005", shown())

        picks.picks = MusicPicks(quickPicks = listOf(testSong("song0000006")))
        viewModel.refresh()

        assertEquals("song0000006", shown())
        assertEquals(2, picks.requests)
    }

    @Test
    fun mood_narrowsHomeDown_andBack() {
        val workout = MusicChip("Workout", "params1")
        music.homePage = music.homePage.copy(chips = listOf(workout))
        picks.picks = MusicPicks(quickPicks = listOf(testSong("song0000005")))
        val viewModel = MusicHomeViewModel(music, player, picks, accounts)
        fun state() = viewModel.uiState.value as MusicHomeUiState.Ready

        viewModel.selectMood(workout)
        assertEquals("Workout", state().mood)
        assertTrue("a mood shows only its own shelves", state().picks.quickPicks.isEmpty())

        viewModel.selectMood(workout)
        assertEquals(null, state().mood)
        assertEquals(listOf(null, "params1", null), music.moods)
    }

    @Test
    fun home_startsOver_whenTheProfileChanges() {
        val workout = MusicChip("Workout", "params1")
        music.homePage = music.homePage.copy(chips = listOf(workout))
        val viewModel = MusicHomeViewModel(music, player, picks, accounts)
        fun state() = viewModel.uiState.value as MusicHomeUiState.Ready
        assertFalse(state().isPersonal)
        viewModel.selectMood(workout)

        music.homePage = MusicHomePage(listOf(MusicSection("My mixes", listOf(testSong()))), null)
        accounts.activate(testProfile())

        assertTrue(state().isPersonal)
        assertEquals("the mood was the visitor's", null, state().mood)
        assertEquals("My mixes", state().sections.single().title)
        assertEquals(3, music.moods.size)
    }

    @Test
    fun home_loadsOnce_whenAProfileIsActiveFromTheStart() {
        accounts.activate(testProfile())

        MusicHomeViewModel(music, player, picks, accounts)

        assertEquals(1, music.moods.size)
    }

    @Test
    fun expiredSignIn_isShown_untilSignedInAgain() {
        accounts.activate(testProfile())
        music.homePage = music.homePage.copy(isSignInExpired = true)
        val viewModel = MusicHomeViewModel(music, player, picks, accounts)
        fun state() = viewModel.uiState.value as MusicHomeUiState.Ready
        assertTrue(state().isSignInExpired)
        assertFalse("a visitor's shelves", state().isPersonal)

        // The same profile again, with new cookies.
        music.homePage = music.homePage.copy(isSignInExpired = false)
        accounts.activate(testProfile().copy(avatarUrl = "https://yt3/new"))

        assertFalse(state().isSignInExpired)
        assertTrue(state().isPersonal)
    }

    @Test
    fun home_errorThenRetry() {
        music.error = ExtractorException.Network("offline")
        val viewModel = MusicHomeViewModel(music, player, picks, accounts)
        assertTrue(viewModel.uiState.value is MusicHomeUiState.Error)

        music.error = null
        viewModel.retry()

        assertTrue(viewModel.uiState.value is MusicHomeUiState.Ready)
    }

    @Test
    fun tappingASong_startsItsRadio() {
        val viewModel = MusicHomeViewModel(music, player, picks, accounts)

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
