package com.utube.core.player.music

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class CrossfaderTest {

    @Test
    fun fading_isEquallyLoudAllTheWay() {
        assertEquals(1f, Crossfader.fadeOut(0f), 1e-6f)
        assertEquals(0f, Crossfader.fadeIn(0f), 1e-6f)
        assertEquals(0f, Crossfader.fadeOut(1f), 1e-6f)
        assertEquals(1f, Crossfader.fadeIn(1f), 1e-6f)
        for (i in 0..10) {
            val power = Crossfader.fadeIn(i / 10f).let { it * it } + Crossfader.fadeOut(i / 10f).let { it * it }
            assertEquals(1f, power, 1e-5f)
        }
        assertEquals("a late look doesn't overshoot", 1f, Crossfader.fadeIn(1.4f), 1e-6f)
    }

    @Test
    fun aSong_isFoundInTheCacheAgain_whateverItsAddress() {
        fun key(url: String) = SongCache.key("song0000001", Uri.parse(url))
        val first = key("https://r1.googlevideo.com/videoplayback?itag=251&lmt=17&expire=1&sig=a")

        assertEquals(first, key("https://r9.googlevideo.com/videoplayback?expire=2&itag=251&lmt=17&sig=b"))
        assertNotEquals("another quality", first, key("https://r1.googlevideo.com/videoplayback?itag=140&lmt=17"))
        assertNotEquals("a new upload", first, key("https://r1.googlevideo.com/videoplayback?itag=251&lmt=18"))
        assertEquals("https://example.com/a.m4a", key("https://example.com/a.m4a"))
    }
}
