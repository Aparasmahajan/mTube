package com.utube.music

import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.music.MusicSearchFilter
import com.utube.core.extractor.music.MusicSearchPage
import com.utube.core.extractor.music.MusicSection
import com.utube.core.player.music.toTrack
import com.utube.core.testing.FakeMusicController
import com.utube.core.testing.FakeMusicExtractor
import com.utube.core.testing.FakeUserPreferencesRepository
import com.utube.core.testing.MainDispatcherRule
import com.utube.core.testing.testSong
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class MainViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val music = FakeMusicExtractor()
    private val controller = FakeMusicController()
    private val viewModel by lazy { MainViewModel(FakeUserPreferencesRepository(), music, controller) }

    @Test
    fun askingForASong_playsTheBestMatch() {
        music.searchPages[MusicSearchFilter.SONGS] =
            MusicSearchPage(listOf(MusicSection(null, listOf(testSong("song0000001"), testSong("song0000002")))), null)

        viewModel.playFromSearch("get lucky")

        assertEquals(listOf("get lucky" to MusicSearchFilter.SONGS), music.searches)
        assertEquals("song0000001", controller.state.value.current?.videoId)
    }

    @Test
    fun askingForMusic_goesOnWithTheQueue() {
        viewModel.playFromSearch("")
        assertNull(controller.state.value.current)

        controller.startRadio(testSong("song0000001").toTrack())
        controller.togglePlayPause()
        viewModel.playFromSearch("")
        assertTrue(controller.state.value.isPlaying)
        assertTrue(music.searches.isEmpty())
    }

    @Test
    fun offline_nothingHappens() {
        music.error = ExtractorException.Network("offline")
        viewModel.playFromSearch("get lucky")
        assertNull(controller.state.value.current)
    }
}
