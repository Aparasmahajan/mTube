package com.utube.feature.musicplayer

import android.content.Intent
import com.utube.core.data.model.EqualizerSettings
import com.utube.core.player.music.EqualizerPreset
import com.utube.core.player.music.MusicEqualizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EqualizerTest {

    private val equalizer = object : MusicEqualizer {
        override val state = MutableStateFlow(EqualizerSettings(enabled = true))
        override fun change(block: (EqualizerSettings) -> EqualizerSettings) = state.update(block)
        override fun systemPanel() = Intent()
    }
    private val viewModel = EqualizerViewModel(equalizer)
    private val state get() = equalizer.state.value

    @Test
    fun bandFrequencies_readLikeAudioApps() {
        assertEquals("60 Hz", frequencyLabel(60))
        assertEquals("910 Hz", frequencyLabel(910))
        assertEquals("1 kHz", frequencyLabel(1_000))
        assertEquals("3.6 kHz", frequencyLabel(3_600))
        assertEquals("14 kHz", frequencyLabel(14_000))
    }

    @Test
    fun movingABand_makesAPresetCustom_inHalfDecibels() {
        viewModel.use(EqualizerPreset.ROCK)
        assertEquals("ROCK", state.preset)

        viewModel.setGain(0, 3.3f)

        assertNull(state.preset)
        assertEquals(3.5f, state.gains.first())
        assertEquals("the others stay", EqualizerPreset.ROCK.gains.drop(1), state.gains.drop(1))
    }

    @Test
    fun touchingABandWithoutMovingIt_keepsThePreset() {
        viewModel.use(EqualizerPreset.ROCK)
        viewModel.setGain(0, EqualizerPreset.ROCK.gains.first())
        assertEquals("ROCK", state.preset)
    }

    @Test
    fun ownPresets_areKept_replaced_andDeleted() {
        viewModel.setGain(0, 6f)
        assertTrue(viewModel.save(" Car "))
        assertEquals("Car", state.preset)

        viewModel.setGain(0, 9f)
        assertTrue(viewModel.save("Car"))
        assertEquals(9f, state.saved.single().gains.first())

        assertFalse("a built-in one's name", viewModel.save("ROCK"))
        assertFalse(viewModel.save("  "))

        viewModel.delete("Car")
        assertTrue(state.saved.isEmpty())
        assertNull(state.preset)
        assertEquals("still sounds the same", 9f, state.gains.first())
    }

    @Test
    fun reset_isFlat_butKeepsOwnPresets() {
        viewModel.setGain(0, 6f)
        viewModel.save("Car")
        viewModel.setBassBoost(70)
        viewModel.setSurround(120)
        assertEquals(100, state.surround)

        viewModel.reset()

        assertEquals(EqualizerSettings.FLAT, state.gains)
        assertEquals(0, state.bassBoost + state.surround)
        assertEquals(1, state.saved.size)
        assertTrue("stays on", state.enabled)
    }

    @Test
    fun theFinger_setsTheGain_withinTheSliders() {
        assertEquals(0f, gainAt(0.5f))
        assertEquals("easily put back", 0f, gainAt(0.49f))
        assertEquals(12f, gainAt(0f))
        assertEquals(-12f, gainAt(1.3f))
        assertEquals(6f, gainAt(0.3f), 0.01f)
    }
}
