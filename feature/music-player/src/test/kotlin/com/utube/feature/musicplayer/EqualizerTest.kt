package com.utube.feature.musicplayer

import org.junit.Assert.assertEquals
import org.junit.Test

class EqualizerTest {

    @Test
    fun bandFrequencies_readLikeAudioApps() {
        assertEquals("60 Hz", frequencyLabel(60))
        assertEquals("910 Hz", frequencyLabel(910))
        assertEquals("1 kHz", frequencyLabel(1_000))
        assertEquals("3.6 kHz", frequencyLabel(3_600))
        assertEquals("14 kHz", frequencyLabel(14_000))
    }
}
