package com.utube.core.player.music

import kotlin.random.Random

/**
 * Shuffling rearranges the queue itself, as YouTube Music does, so what's shown as up next, in the app and in
 * the car, is what plays next. Both functions give positions in the queue as it is now, in their new order.
 */

/** All [count] songs in any order, but the [current] one first: everything else is still to come. */
internal fun shuffledOrder(current: Int, count: Int, random: Random = Random.Default): List<Int> =
    listOf(current) + (0 until count).filter { it != current }.shuffled(random)

/**
 * Back to the order the songs had [before] shuffling. [now] is the queue's song ids. Songs that came since stay
 * behind the song they were put after ("Play next"), and those at the end of the queue stay at the end.
 */
internal fun unshuffledOrder(now: List<String>, before: List<String>): List<Int> {
    // A song can be in the queue more than once.
    val places = before.indices.groupByTo(HashMap()) { before[it] }
    val known = now.map { places[it]?.removeFirstOrNull() }
    val lastKnown = known.indexOfLast { it != null }
    var previous = -1
    val keys = known.mapIndexed { index, place ->
        if (place != null) previous = place
        if (index > lastKnown) Int.MAX_VALUE else previous
    }
    return now.indices.sortedBy { keys[it] }
}
