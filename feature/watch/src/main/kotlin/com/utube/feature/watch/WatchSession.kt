package com.utube.feature.watch

import com.utube.core.data.repository.HiddenItems
import com.utube.core.extractor.model.VideoDetails
import com.utube.core.extractor.model.VideoSummary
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

    /** What plays after [details]: the first related video that wasn't just played or turned down, isn't a Short and isn't in [skip]. */
    @Synchronized
    fun nextOf(details: VideoDetails, hidden: HiddenItems = HiddenItems(), skip: Set<String> = emptySet()): VideoSummary? {
        val candidates = details.related.filter { it.id != details.id && !it.isShort && it.id !in skip && hidden.allows(it) }
        return candidates.firstOrNull { it.id !in previous } ?: candidates.firstOrNull()
    }

    /** The caption language picked last, so captions stay on from one video to the next. */
    @Volatile
    var captionLanguage: String? = null

    private companion object {
        const val MAX_HISTORY = 50
    }
}
