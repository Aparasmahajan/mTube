package com.utube.core.data.repository

import org.junit.Assert.assertEquals
import org.junit.Test

class ResumePositionTest {
    @Test
    fun resumesInTheMiddleOnly() {
        assertEquals(0L, resumeFrom(5_000, 600))
        assertEquals(120_000L, resumeFrom(120_000, 600))
        assertEquals("last 5 % counts as finished", 0L, resumeFrom(580_000, 600))
        assertEquals("short videos keep a 10 s tail", 0L, resumeFrom(52_000, 60))
        assertEquals("unknown duration resumes", 30_000L, resumeFrom(30_000, null))
    }
}
