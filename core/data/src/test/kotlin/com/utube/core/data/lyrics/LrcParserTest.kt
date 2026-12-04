package com.utube.core.data.lyrics

import com.utube.core.data.model.LyricLine
import com.utube.core.data.model.indexAt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcParserTest {

    @Test
    fun readsTimesFractionsAndRepeatedTags() {
        val lines = LrcParser.parse(
            """
            [ar:Artist]
            [ti:Song]
            [00:01.5] first
            [00:02.25]second
            [00:10.123] third
            [00:04.00][00:20.00] chorus
            [00:06.00]
            not timed
            """.trimIndent(),
        )

        assertEquals(
            listOf(
                LyricLine(1_500, "first"),
                LyricLine(2_250, "second"),
                LyricLine(4_000, "chorus"),
                LyricLine(6_000, ""),
                LyricLine(10_123, "third"),
                LyricLine(20_000, "chorus"),
            ),
            lines,
        )
    }

    @Test
    fun offsetShiftsEveryLine() {
        val lines = LrcParser.parse("[offset:+500]\n[00:01.00] a\n[00:00.20] b")

        assertEquals(listOf(LyricLine(0, "b"), LyricLine(500, "a")), lines)
    }

    @Test
    fun plainTextHasNoLines() {
        assertTrue(LrcParser.parse("just words\nmore words").isEmpty())
    }

    @Test
    fun indexAt_findsTheLineInProgress() {
        val lines = listOf(LyricLine(1_000, "a"), LyricLine(2_000, "b"), LyricLine(3_000, "c"))

        assertEquals(-1, lines.indexAt(999))
        assertEquals(0, lines.indexAt(1_000))
        assertEquals(1, lines.indexAt(2_999))
        assertEquals(2, lines.indexAt(60_000))
        assertEquals(-1, emptyList<LyricLine>().indexAt(5))
    }
}
