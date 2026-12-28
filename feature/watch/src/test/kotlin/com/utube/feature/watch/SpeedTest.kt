package com.utube.feature.watch

import com.utube.core.ui.format.speedLabel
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
}
