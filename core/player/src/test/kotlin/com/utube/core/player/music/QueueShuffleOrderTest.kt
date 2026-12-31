package com.utube.core.player.music

import androidx.media3.common.C
import androidx.media3.exoplayer.source.ShuffleOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class QueueShuffleOrderTest {

    private fun ShuffleOrder.all(): List<Int> =
        generateSequence(firstIndex.takeIf { it != C.INDEX_UNSET }) { getNextIndex(it).takeIf { next -> next != C.INDEX_UNSET } }.toList()

    private fun ShuffleOrder.allBackwards(): List<Int> =
        generateSequence(lastIndex.takeIf { it != C.INDEX_UNSET }) { getPreviousIndex(it).takeIf { next -> next != C.INDEX_UNSET } }.toList()

    @Test
    fun startsAtTheChosenSong_andPlaysEveryOtherOnce() {
        val order = QueueShuffleOrder.startingAt(7, 50)

        assertEquals(7, order.firstIndex)
        assertEquals((0 until 50).toList(), order.all().sorted())
        assertNotEquals("mixed", (0 until 50).toList(), order.all())
        assertEquals(order.all().reversed(), order.allBackwards())
    }

    @Test
    fun playNext_isNext_andTheQueuesEndComesLast() {
        val order = QueueShuffleOrder(intArrayOf(2, 0, 1))

        assertEquals("after song 2, the queue's last", listOf(2, 3, 0, 1), order.withNext(2).all())
        assertEquals("after song 0", listOf(3, 0, 1, 2), order.cloneAndInsert(1, 1).all())
        assertEquals("at the end", listOf(2, 0, 1, 3, 4), order.cloneAndInsert(3, 2).all())
    }

    @Test
    fun removing_keepsTheOrderOfTheRest() {
        val order = QueueShuffleOrder(intArrayOf(4, 2, 0, 3, 1))

        assertEquals(listOf(2, 0, 1), order.cloneAndRemove(1, 3).all())
        assertEquals(emptyList<Int>(), order.cloneAndClear().all())
        assertEquals("a new queue", listOf(0, 1, 2), order.cloneAndClear().cloneAndInsert(0, 3).all().sorted())
    }
}
