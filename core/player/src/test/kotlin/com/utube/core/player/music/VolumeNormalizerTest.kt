package com.utube.core.player.music

import org.junit.Assert.assertEquals
import org.junit.Test

class VolumeNormalizerTest {

    @Test
    fun loudSongsAreTurnedDown_quietOnesAreLeftAlone() {
        assertEquals(0.5f, normalizedVolume(6.02), 0.01f)
        assertEquals(1f, normalizedVolume(-4.0), 0f)
        assertEquals(1f, normalizedVolume(null), 0f)
        assertEquals("never below about −20 dB", 0.1f, normalizedVolume(60.0), 0f)
    }
}
