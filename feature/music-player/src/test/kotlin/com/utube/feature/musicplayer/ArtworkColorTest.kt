package com.utube.feature.musicplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArtworkColorTest {

    private val red = 0xFFD02020.toInt()
    private val blue = 0xFF2030C0.toInt()
    private val grey = 0xFF808080.toInt()

    private fun pixels(vararg parts: Pair<Int, Int>) = parts.flatMap { (color, count) -> List(count) { color } }.toIntArray()

    @Test
    fun aBrightSubject_beatsADullBackground() = assertEquals(red, standoutColor(pixels(grey to 900, red to 100)))

    @Test
    fun theLargerOfTwoColors_wins() = assertEquals(blue, standoutColor(pixels(red to 300, blue to 700)))

    @Test
    fun aGreyCover_staysGrey() = assertEquals(grey, standoutColor(pixels(grey to 100)))

    @Test
    fun aBlackCover_isBlack() = assertEquals(0xFF000000.toInt(), standoutColor(pixels(0xFF000000.toInt() to 10)))

    @Test
    fun nothing_hasNoColor() = assertNull(standoutColor(IntArray(0)))
}
