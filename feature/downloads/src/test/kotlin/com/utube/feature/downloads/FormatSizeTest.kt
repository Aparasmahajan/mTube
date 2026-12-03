package com.utube.feature.downloads

import org.junit.Assert.assertEquals
import org.junit.Test

class FormatSizeTest {
    @Test
    fun sizes_useDecimalUnits() {
        assertEquals("512 KB", formatSize(512_000))
        assertEquals("153 MB", formatSize(152_600_000))
        assertEquals("1.2 GB", formatSize(1_234_000_000))
    }
}
