package com.utube.core.player.music

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.ShuffleOrder
import kotlin.random.Random

/**
 * The order songs play in while shuffling: [order] holds queue positions, first to last.
 *
 * Songs added later keep the place they were given: "Play next" is next, and those at the end of the
 * queue come last. (Media3's own order would scatter them among the rest.)
 */
@OptIn(UnstableApi::class)
internal class QueueShuffleOrder(private val order: IntArray = IntArray(0), private val random: Random = Random.Default) : ShuffleOrder {

    /** Where each queue position is in [order]. */
    private val places = IntArray(order.size).also { places -> order.forEachIndexed { place, index -> places[index] = place } }

    override fun getLength(): Int = order.size

    override fun getNextIndex(index: Int): Int = order.getOrElse(places[index] + 1) { C.INDEX_UNSET }

    override fun getPreviousIndex(index: Int): Int = order.getOrElse(places[index] - 1) { C.INDEX_UNSET }

    override fun getFirstIndex(): Int = order.firstOrNull() ?: C.INDEX_UNSET

    override fun getLastIndex(): Int = order.lastOrNull() ?: C.INDEX_UNSET

    override fun cloneAndInsert(insertionIndex: Int, insertionCount: Int): ShuffleOrder {
        val added = IntArray(insertionCount) { insertionIndex + it }
        if (order.isEmpty()) return QueueShuffleOrder(added.apply { shuffle(random) }, random)
        val place = when (insertionIndex) {
            order.size -> order.size
            0 -> 0
            else -> places[insertionIndex - 1] + 1
        }
        val moved = order.map { if (it >= insertionIndex) it + insertionCount else it }
        return QueueShuffleOrder((moved.take(place) + added.toList() + moved.drop(place)).toIntArray(), random)
    }

    override fun cloneAndRemove(indexFrom: Int, indexToExclusive: Int): ShuffleOrder {
        val count = indexToExclusive - indexFrom
        val left = order.filter { it !in indexFrom until indexToExclusive }.map { if (it >= indexToExclusive) it - count else it }
        return QueueShuffleOrder(left.toIntArray(), random)
    }

    override fun cloneAndClear(): ShuffleOrder = QueueShuffleOrder(random = random)

    /** With one more song at the end of the queue that plays right after [current]. */
    fun withNext(current: Int): QueueShuffleOrder {
        val place = places[current] + 1
        return QueueShuffleOrder((order.take(place) + order.size + order.drop(place)).toIntArray(), random)
    }

    companion object {
        /** The order [timeline] plays in now. */
        fun of(timeline: Timeline): QueueShuffleOrder {
            val order = generateSequence(timeline.getFirstWindowIndex(true)) { timeline.getNextWindowIndex(it, Player.REPEAT_MODE_OFF, true) }
            return QueueShuffleOrder(order.takeWhile { it != C.INDEX_UNSET }.toList().toIntArray())
        }

        /** All [count] songs in any order, but [first] first: with it anywhere else, those before it wouldn't play. */
        fun startingAt(first: Int, count: Int, random: Random = Random.Default): QueueShuffleOrder {
            val others = (0 until count).filter { it != first }.shuffled(random)
            return QueueShuffleOrder((listOf(first) + others).toIntArray(), random)
        }
    }
}
