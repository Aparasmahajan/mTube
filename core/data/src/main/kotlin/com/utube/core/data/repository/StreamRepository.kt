package com.utube.core.data.repository

import com.utube.core.extractor.model.CaptionCue
import com.utube.core.extractor.model.ResolvedVideo
import com.utube.core.extractor.model.SubtitleTrack

/** Video details plus playable streams. */
interface StreamRepository {

    /**
     * Returns [videoId]'s details and streams. Recent results are served from memory; pass
     * [refresh] to re-resolve (for example after a 403 because the signed URLs expired).
     *
     * @throws com.utube.core.extractor.ExtractorException
     */
    suspend fun getVideo(videoId: String, refresh: Boolean = false): ResolvedVideo

    /** The lines of a caption track from [ResolvedVideo.streams]. */
    suspend fun captions(track: SubtitleTrack): List<CaptionCue>
}
