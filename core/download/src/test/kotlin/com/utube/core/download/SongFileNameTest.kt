package com.utube.core.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SongFileNameTest {

    @Test
    fun namesTheArtistAndTheSong() {
        assertEquals("Queen - Bohemian Rhapsody", songFileName("Queen", "Bohemian Rhapsody"))
        assertEquals("no artist known", "Untitled", songFileName("", "Untitled"))
    }

    @Test
    fun leavesOutWhatFileSystemsDontTake() {
        assertEquals("AC_DC - What_ _Live_", songFileName("AC/DC", "What? \"Live\""))
        assertEquals("a playlist can't lead out of its folder", "_.._Movies", "../../Movies".toFileName())
        assertEquals("Mix", " ...Mix... ".toFileName())
        assertEquals("nothing left", "Song", songFileName("", "..."))
    }

    @Test
    fun longNames_areCutBetweenLetters() {
        val name = songFileName("अरिजीत सिंह", "तुम ही हो ".repeat(30))

        assertTrue(name.toByteArray().size <= 180)
        assertTrue(name.startsWith("अरिजीत सिंह - तुम ही हो"))
        assertEquals("no half emoji", "🎵".repeat(45), "🎵".repeat(100).toFileName())
    }
}
