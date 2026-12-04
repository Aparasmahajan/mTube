package com.utube.feature.lyrics

import com.utube.core.data.model.LyricLine
import com.utube.core.data.model.Lyrics
import com.utube.core.extractor.ExtractorException
import com.utube.core.player.music.MusicTrack
import com.utube.core.testing.FakeLyricsRepository
import com.utube.core.testing.FakeMusicController
import com.utube.core.testing.MainDispatcherRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class LyricsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val controller = FakeMusicController()
    private val repository = FakeLyricsRepository()

    private fun track(id: String) = MusicTrack(id, "Title $id", "Artist, Guest", album = "Album", durationSeconds = 180)

    private val synced = Lyrics.Synced(listOf(LyricLine(1_000, "hello")), "LRCLIB")

    @Test
    fun nothingPlaying_hasNoTrack() {
        val state = LyricsViewModel(controller, repository).uiState.value

        assertNull(state.track)
        assertTrue(repository.queries.isEmpty())
    }

    @Test
    fun loadsLyricsForTheCurrentSong_withItsDetails() {
        repository.answers["song0000001"] = synced
        controller.play(listOf(track("song0000001")))

        val state = LyricsViewModel(controller, repository).uiState.value

        assertEquals(LyricsContent.Loaded(synced), state.content)
        val query = repository.queries.single()
        assertEquals("Title song0000001", query.title)
        assertEquals("Artist, Guest", query.artists)
        assertEquals("Album", query.album)
        assertEquals(180, query.durationSeconds)
    }

    @Test
    fun followsSkipsToTheNextSong() {
        repository.answers["song0000002"] = Lyrics.Plain("words", null)
        controller.play(listOf(track("song0000001"), track("song0000002")))
        val viewModel = LyricsViewModel(controller, repository)
        assertEquals(LyricsContent.NotFound, viewModel.uiState.value.content)

        controller.next()

        assertEquals("song0000002", viewModel.uiState.value.track?.videoId)
        assertEquals(LyricsContent.Loaded(Lyrics.Plain("words", null)), viewModel.uiState.value.content)
    }

    @Test
    fun queueChangesThatKeepTheSong_doNotReload() {
        controller.play(listOf(track("song0000001")))
        val viewModel = LyricsViewModel(controller, repository)

        controller.addToQueue(listOf(track("song0000002")))
        controller.togglePlayPause()

        assertEquals(1, repository.queries.size)
        assertEquals("song0000001", viewModel.uiState.value.track?.videoId)
    }

    @Test
    fun failure_showsErrorAndRetryReloads() {
        repository.answers["song0000001"] = ExtractorException.Network("offline")
        controller.play(listOf(track("song0000001")))
        val viewModel = LyricsViewModel(controller, repository)
        assertTrue(viewModel.uiState.value.content is LyricsContent.Error)

        repository.answers["song0000001"] = synced
        viewModel.retry()

        assertEquals(LyricsContent.Loaded(synced), viewModel.uiState.value.content)
    }

    @Test
    fun tappingALine_seeks() {
        controller.play(listOf(track("song0000001")))

        LyricsViewModel(controller, repository).seekTo(42_000)

        assertEquals(42_000, controller.position)
    }
}
