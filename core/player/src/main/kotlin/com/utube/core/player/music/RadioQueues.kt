package com.utube.core.player.music

import androidx.media3.common.MediaItem
import com.utube.core.extractor.music.QueuePage
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Tells the music controller about queues that a media browser (the car) set on the player itself:
 * whether it's a radio, and where that goes on. The items carry the queue's number.
 */
@Singleton
internal class RadioQueues @Inject constructor() {
    private val counter = AtomicInteger()

    @Volatile
    private var latest: Pair<Int, QueuePage?>? = null

    /** Marks [items] as a new queue; [radio] is the page they came from when it can go on. */
    fun mark(items: List<MediaItem>, radio: QueuePage?): List<MediaItem> {
        val id = counter.incrementAndGet()
        latest = id to radio
        return items.map { item ->
            val metadata = item.mediaMetadata
            val extras = (metadata.extras ?: android.os.Bundle()).apply { putInt(EXTRA_QUEUE, id) }
            item.buildUpon().setMediaMetadata(metadata.buildUpon().setExtras(extras).build()).build()
        }
    }

    /** The queue [item] was marked with, or 0. */
    fun idOf(item: MediaItem): Int = item.mediaMetadata.extras?.getInt(EXTRA_QUEUE) ?: 0

    fun radio(id: Int): QueuePage? = latest?.takeIf { it.first == id }?.second

    private companion object {
        const val EXTRA_QUEUE = "utube.queue"
    }
}
