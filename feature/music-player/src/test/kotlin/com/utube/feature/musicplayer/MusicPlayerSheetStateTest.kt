package com.utube.feature.musicplayer

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicPlayerSheetStateTest {

    @Test
    fun followsTheFinger_andKeepsWhatGoesPastTheEnds() {
        val sheet = MusicPlayerSheetState(open = false)

        sheet.drag(-250f, 1_000f)
        assertEquals(0.25f, sheet.fraction, 0.001f)

        sheet.drag(300f, 1_000f)
        assertEquals(0f, sheet.fraction, 0.001f)
        assertEquals("50 px below the bar's place", 50f, sheet.over, 0.01f)

        sheet.drag(-150f, 1_000f)
        assertEquals("first back up to it", 0f, sheet.over, 0.01f)
        assertEquals(0.1f, sheet.fraction, 0.001f)
    }

    @Test
    fun aFlickDecides_otherwiseTheNearerEnd() {
        val sheet = MusicPlayerSheetState(open = false)
        sheet.drag(-300f, 1_000f)

        assertEquals(0f, sheet.target(0f, 500f))
        assertEquals(1f, sheet.target(-900f, 500f))
        sheet.drag(-400f, 1_000f)
        assertEquals(1f, sheet.target(0f, 500f))
        assertEquals(0f, sheet.target(900f, 500f))
    }

    @Test
    fun theCover_leavesRoomForTheControls() {
        val phone = coverPlace(411.dp, 891.dp, 24.dp, 24.dp)
        assertFalse(phone.isBeside)
        assertEquals(363.dp, phone.size)

        val short = coverPlace(360.dp, 640.dp, 24.dp, 0.dp)
        assertTrue("${short.size}", short.size < 210.dp)

        val landscape = coverPlace(891.dp, 411.dp, 24.dp, 0.dp)
        assertTrue(landscape.isBeside)
        assertTrue(landscape.top + landscape.size <= 411.dp)
    }
}
