package com.utube.core.player.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class QueueOrderTest {

    private fun unshuffled(now: String, before: String): String {
        val songs = now.map { it.toString() }
        return unshuffledOrder(songs, before.map { it.toString() }).joinToString("") { songs[it] }
    }

    @Test
    fun shuffling_startsAtTheCurrentSong_andKeepsEveryOtherOnce() {
        val order = shuffledOrder(current = 7, count = 50)

        assertEquals(7, order.first())
        assertEquals((0 until 50).toList(), order.sorted())
        assertNotEquals("mixed", (0 until 50).toList() - 7, order.drop(1))
        assertEquals(listOf(0), shuffledOrder(current = 0, count = 1))
    }

    @Test
    fun turningItOff_bringsTheOldOrderBack() {
        assertEquals("abcde", unshuffled("caebd", "abcde"))
        assertEquals("without what was removed", "abde", unshuffled("aebd", "abcde"))
        assertEquals("a song that's there twice", "abac", unshuffled("aacb", "abac"))
    }

    @Test
    fun turningItOff_keepsNewSongsWhereTheyWerePut() {
        assertEquals("played next after c", "abcxde", unshuffled("cxaebd", "abcde"))
        assertEquals("added to the end", "abcdexy", unshuffled("caebdxy", "abcde"))
        assertEquals("nothing known", "xy", unshuffled("xy", "ab"))
    }
}
