package com.utube.feature.musicplayer

import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.music.MusicSection
import com.utube.core.player.music.toTrack
import com.utube.core.testing.FakeMusicController
import com.utube.core.testing.FakeMusicExtractor
import com.utube.core.testing.MainDispatcherRule
import com.utube.core.testing.testSong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class RelatedViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val controller = FakeMusicController()
    private val music = FakeMusicExtractor()
    // Not before the rule has set the main dispatcher.
    private val viewModel by lazy { RelatedViewModel(controller, music) }
    private var watching: Job? = null

    private fun watch() {
        watching = CoroutineScope(mainDispatcherRule.dispatcher).launch { viewModel.state.collect {} }
    }

    private fun titles() = (viewModel.state.value as RelatedState.Ready).sections.map { it.title }

    @After
    fun stop() {
        watching?.cancel()
    }

    @Test
    fun followsThePlayingSong() {
        music.related["song0000001"] = listOf(MusicSection("Like one", listOf(testSong("song0000008"))))
        music.related["song0000002"] = listOf(MusicSection("Like two", listOf(testSong("song0000009"))))
        controller.play(listOf(testSong("song0000001").toTrack(), testSong("song0000002").toTrack()))

        watch()
        assertEquals(listOf("Like one"), titles())

        controller.next()
        assertEquals(listOf("Like two"), titles())
    }

    @Test
    fun retry_asksAgain() {
        music.error = ExtractorException.Network("offline")
        controller.play(listOf(testSong("song0000001").toTrack()))
        watch()
        assertTrue(viewModel.state.value is RelatedState.Error)

        music.error = null
        viewModel.retry()
        assertEquals(emptyList<String>(), titles())
    }

    @Test
    fun aSleepTime_isOneToTwelveHours() {
        assertEquals(1, sleepMinutes("1"))
        assertEquals(720, sleepMinutes("720"))
        listOf("", "0", "721", "abc").forEach { assertNull(it, sleepMinutes(it)) }
    }
}
