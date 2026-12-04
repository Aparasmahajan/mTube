package com.utube.feature.watch

import org.junit.Assert.assertEquals
import org.junit.Test

class SpeedTest {

    @Test
    fun labels() {
        assertEquals("1×", speedLabel(1f))
        assertEquals("0.25×", speedLabel(0.25f))
        assertEquals("1.5×", speedLabel(1.5f))
        assertEquals("1.05×", speedLabel(1.05f))
        assertEquals("10×", speedLabel(10f))
    }

    @Test
    fun snapsToStepsInsideTheRange() {
        assertEquals(1.25f, snap(1.2632f, 5f), 0.0001f)
        assertEquals(0.25f, snap(0.1f, 5f), 0.0001f)
        assertEquals(5f, snap(7.3f, 5f), 0.0001f)
        assertEquals(7.3f, snap(7.3f, 10f), 0.0001f)
    }
}
