package com.utube.feature.watch

import javax.inject.Inject
import javax.inject.Singleton

/**
 * The videos played one after another in the player, for its Previous button (as on YouTube).
 * Opening a video from outside the player (a feed, search) starts a fresh history; reopening the
 * current video from the mini player keeps it.
 */
@Singleton
class WatchSession @Inject constructor() {
    private val previous = ArrayDeque<String>()
    private var current: String? = null
    private var expected: String? = null

    /** A watch page for [videoId] opened. */
    @Synchronized
    fun arrived(videoId: String) {
        if (videoId != expected && videoId != current) previous.clear()
        expected = null
        current = videoId
    }

    /** The player moves on from [from] to [to]: Next, or a related video. */
    @Synchronized
    fun advance(from: String, to: String) {
        if (previous.lastOrNull() != from) previous.addLast(from)
        while (previous.size > MAX_HISTORY) previous.removeFirst()
        expected = to
    }

    /** The video played before the current one, taken off the history; null at the start. */
    @Synchronized
    fun back(): String? = previous.removeLastOrNull()?.also { expected = it }

    private companion object {
        const val MAX_HISTORY = 50
    }
}
