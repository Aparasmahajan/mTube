package com.utube.core.player.music

import org.junit.Assert.assertEquals
import org.junit.Test

class SleepFadeTest {

    @Test
    fun fadesOverTheLastSeconds() {
        assertEquals(1f, sleepVolume(60_000), 0f)
        assertEquals(1f, sleepVolume(SLEEP_FADE_MS), 0f)
        assertEquals(0.5f, sleepVolume(SLEEP_FADE_MS / 2), 0.001f)
        assertEquals(0f, sleepVolume(0), 0f)
        assertEquals("a late check", 0f, sleepVolume(-500), 0f)
    }
}
