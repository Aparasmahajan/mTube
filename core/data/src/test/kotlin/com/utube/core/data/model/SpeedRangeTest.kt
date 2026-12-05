package com.utube.core.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

class SpeedRangeTest {

    @Test
    fun defaultRange_isAQuarterToTwoAndAHalfInQuarterSteps() {
        assertEquals(listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.25f, 2.5f), SpeedRange().values)
    }

    @Test
    fun normalSpeedIsAlwaysOffered_andSpeedsSnapToTheNearestValue() {
        val range = SpeedRange(min = 0.25f, max = 2f, step = 0.5f)
        assertEquals(listOf(0.25f, 0.75f, 1f, 1.25f, 1.75f), range.values)
        assertEquals(1.25f, range.snap(1.3f))
        assertEquals(1.75f, range.snap(9f))
    }
}
