package com.utube.core.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SkipRangeTest {

    private val ranges = listOf(SkipRange(10_000, 30_000, "sponsor"), SkipRange(60_000, 61_000, "selfpromo"))

    @Test
    fun insideARange_skipsToItsEnd() {
        assertEquals(ranges[0], ranges.skipAt(10_000))
        assertEquals(ranges[0], ranges.skipAt(29_000))
        assertEquals(ranges[1], ranges.skipAt(60_200))
    }

    @Test
    fun outsideOrAtTheVeryEnd_doesNothing() {
        assertNull(ranges.skipAt(9_999))
        assertNull(ranges.skipAt(29_600))
        assertNull(ranges.skipAt(30_000))
        assertNull(ranges.skipAt(45_000))
    }
}
