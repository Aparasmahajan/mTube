package com.utube.core.player.music

import com.utube.core.data.model.EqualizerSettings
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EqualizerDspTest {

    private fun tone(hz: Double, level: Float = 0.1f, seconds: Double = 1.0) = FloatArray((RATE * seconds).toInt() * 2) { i ->
        level * sin(2 * PI * hz * (i / 2) / RATE).toFloat()
    }

    /** How loud the second half is, once changes have glided in. */
    private fun FloatArray.level(): Double = sqrt(drop(size / 2).sumOf { it.toDouble() * it } / (size / 2))

    /** What [settings] do to a tone, measured on the samples, in decibels. */
    private fun measured(settings: EqualizerSettings, hz: Double): Double {
        val samples = tone(hz)
        val before = samples.level()
        EqualizerDsp(RATE, 2).process(samples, samples.size / 2, settings)
        return 20 * log10(samples.level() / before)
    }

    private fun band(index: Int, db: Float) = EqualizerSettings(enabled = true, gains = EqualizerSettings.FLAT.toMutableList().also { it[index] = db })

    @Test
    fun loweringABand_lowersItsTonesAndNotDistantOnes() {
        val settings = band(5, -12f)

        assertEquals(-12.0, measured(settings, 1_000.0), 0.3)
        assertEquals(0.0, measured(settings, 62.0), 0.3)
        assertEquals(0.0, measured(settings, 12_000.0), 0.3)
    }

    @Test
    fun raisingABand_raisesItOverTheRest_withRoomTakenOffUpFront() {
        val settings = band(5, 12f)

        val raised = measured(settings, 1_000.0)
        val rest = measured(settings, 62.0)
        assertEquals("the difference is what was asked for", 12.0, raised - rest, 0.5)
        assertEquals("half of it is headroom", -6.0, rest, 0.5)
    }

    @Test
    fun theDrawnCurve_isWhatTheSoundGets() {
        val settings = EqualizerSettings(enabled = true, gains = EqualizerPreset.BASS_REDUCER.gains)

        listOf(40.0, 100.0, 250.0, 1_000.0, 5_000.0).forEach { hz ->
            assertEquals("$hz Hz", settings.responseDb(hz).toDouble(), measured(settings, hz), 0.4)
        }
    }

    @Test
    fun bassBoost_isForTheBassOnly() {
        val settings = EqualizerSettings(enabled = true, bassBoost = 100)

        assertTrue(measured(settings, 40.0) - measured(settings, 2_000.0) > 8)
    }

    @Test
    fun loudMusic_neverGoesPastFullScale() {
        val samples = tone(62.0, level = 1f)
        val all = EqualizerSettings(enabled = true, gains = List(10) { 12f }, bassBoost = 100, surround = 100)

        EqualizerDsp(RATE, 2).process(samples, samples.size / 2, all)

        assertTrue("peak ${samples.maxOf { abs(it) }}", samples.all { abs(it) <= 1f })
    }

    @Test
    fun surround_leavesMonoAlone_andWidensStereo() {
        val settings = EqualizerSettings(enabled = true, surround = 100)
        val mono = tone(440.0)
        val before = mono.copyOf()
        EqualizerDsp(RATE, 2).process(mono, mono.size / 2, settings)
        assertArrayEquals(before, mono, 1e-5f)

        val left = tone(440.0).also { samples -> for (i in 1 until samples.size step 2) samples[i] = 0f }
        EqualizerDsp(RATE, 2).process(left, left.size / 2, settings)
        assertTrue("the other side answers in reverse", (left.size / 2 until left.size step 2).any { left[it] > 0.05f && left[it + 1] < -0.01f })
    }

    @Test
    fun turnedOff_itGlidesToNothing_andThenPassesSoundThrough() {
        val dsp = EqualizerDsp(RATE, 2)
        val on = band(5, 12f).copy(bassBoost = 50, surround = 50)
        dsp.process(tone(440.0), RATE, on)
        assertFalse(dsp.isFlat(on))
        assertFalse("still gliding", dsp.isFlat(on.copy(enabled = false)))

        dsp.process(tone(440.0), RATE, on.copy(enabled = false))

        assertTrue(dsp.isFlat(on.copy(enabled = false)))
        val samples = tone(440.0)
        val before = samples.copyOf()
        dsp.process(samples, samples.size / 2, on.copy(enabled = false))
        assertArrayEquals(before, samples, 1e-4f)
    }

    @Test
    fun movingASlider_doesntCrackle() {
        val dsp = EqualizerDsp(RATE, 2)
        val samples = tone(200.0, level = 0.3f)
        val half = samples.size / 4
        dsp.process(samples, half, band(3, -12f))
        val rest = samples.copyOfRange(half * 2, samples.size)
        dsp.process(rest, rest.size / 2, band(3, 12f))

        val steps = (2 until rest.size).maxOf { abs(rest[it] - rest[it - 2]) }
        // A 200 Hz tone at twice the level moves this much from one sample to the next, and a click far more.
        assertTrue("jumped by $steps", steps < 0.05f)
    }

    @Test
    fun highBass_isStrongerThanTheBassBooster_andLeavesTheRest() {
        fun boost(preset: EqualizerPreset) = EqualizerSettings(enabled = true, gains = preset.gains).let { measured(it, 50.0) - measured(it, 3_000.0) }

        assertTrue(boost(EqualizerPreset.HIGH_BASS_BOOSTER) > boost(EqualizerPreset.BASS_BOOSTER) + 4)
        assertEquals("voices stay clear", 0f, EqualizerSettings(gains = EqualizerPreset.HIGH_BASS_BOOSTER.gains).responseDb(3_000.0), 0.5f)
    }

    @Test
    fun presets_areWithinTheSliders() {
        EqualizerPreset.entries.forEach { preset ->
            assertEquals(preset.name, preset.gains, EqualizerSettings.fit(preset.gains))
            assertEquals(preset.name, EqualizerSettings.BANDS_HZ.size, preset.gains.size)
        }
    }

    private companion object {
        const val RATE = 48_000
    }
}
