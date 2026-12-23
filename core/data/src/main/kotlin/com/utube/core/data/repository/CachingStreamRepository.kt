package com.utube.core.data.repository

import com.utube.core.extractor.VideoExtractor
import com.utube.core.extractor.model.ResolvedVideo
import com.utube.core.extractor.model.SubtitleTrack
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Keeps the last few resolved videos in memory, so going back to a watch page doesn't hit
 * YouTube again. Entries expire well before the signed stream URLs do (about 6 hours).
 */
@Singleton
internal class CachingStreamRepository internal constructor(
    private val extractor: VideoExtractor,
    private val now: () -> Long,
) : StreamRepository {

    @Inject
    constructor(extractor: VideoExtractor) : this(extractor, System::currentTimeMillis)

    private class Entry(val video: ResolvedVideo, val storedAt: Long)

    private val mutex = Mutex()
    private val cache = object : LinkedHashMap<String, Entry>(MAX_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>) = size > MAX_ENTRIES
    }

    override suspend fun getVideo(videoId: String, refresh: Boolean): ResolvedVideo {
        if (!refresh) {
            mutex.withLock { cache[videoId] }
                ?.takeIf { now() - it.storedAt < TTL_MS }
                ?.let { return it.video }
        }
        val video = extractor.getVideo(videoId)
        mutex.withLock { cache[videoId] = Entry(video, now()) }
        return video
    }

    override suspend fun captions(track: SubtitleTrack) = extractor.captions(track)

    internal companion object {
        const val MAX_ENTRIES = 16
        const val TTL_MS = 30 * 60 * 1000L
    }
}
