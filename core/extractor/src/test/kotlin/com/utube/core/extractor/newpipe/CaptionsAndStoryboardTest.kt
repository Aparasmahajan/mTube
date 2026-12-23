package com.utube.core.extractor.newpipe

import com.utube.core.extractor.model.CaptionCue
import com.utube.core.extractor.model.Storyboard
import com.utube.core.extractor.model.textAt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CaptionsAndStoryboardTest {

    @Test
    fun json3Url_replacesTheFormat() {
        assertEquals("https://y/api/timedtext?v=a&lang=en&fmt=json3", CaptionParser.json3Url("https://y/api/timedtext?v=a&fmt=vtt&lang=en"))
        assertEquals("https://y/api/timedtext?v=a&fmt=json3", CaptionParser.json3Url("https://y/api/timedtext?v=a&fmt=ttml"))
        assertEquals("https://y/api/timedtext?v=a&fmt=json3", CaptionParser.json3Url("https://y/api/timedtext?fmt=ttml&v=a"))
    }

    @Test
    fun json3_becomesCues_withoutEmptyEvents() {
        val body = """{"wireMagic":"pb3","events":[
            {"tStartMs":0,"dDurationMs":9000,"id":1},
            {"tStartMs":100,"dDurationMs":2000,"segs":[{"utf8":"hello"},{"utf8":" there","tOffsetMs":300}]},
            {"tStartMs":1500,"dDurationMs":500,"aAppend":1,"segs":[{"utf8":"\n"}]},
            {"tStartMs":1600,"dDurationMs":2000,"segs":[{"utf8":"again"}]}]}"""

        val cues = CaptionParser.parse(body)

        assertEquals(listOf(CaptionCue(100, 2100, "hello there"), CaptionCue(1600, 3600, "again")), cues)
        assertEquals("hello there", cues.textAt(200))
        assertEquals("rolling lines overlap", "hello there\nagain", cues.textAt(1700))
        assertNull(cues.textAt(5000))
    }

    @Test
    fun storyboard_findsTheSheetAndCell() {
        val board = Storyboard(listOf("s0", "s1"), 160, 90, columns = 5, rows = 5, totalCount = 40, frameDurationMs = 2000)

        assertEquals(Storyboard.Frame("s0", 0, 0), board.frameAt(0))
        assertEquals(Storyboard.Frame("s0", 320, 90), board.frameAt(14_500)) // frame 7
        assertEquals(Storyboard.Frame("s1", 0, 0), board.frameAt(50_000)) // frame 25
        assertEquals("past the end: the last frame", Storyboard.Frame("s1", 640, 180), board.frameAt(999_999))
    }
}
