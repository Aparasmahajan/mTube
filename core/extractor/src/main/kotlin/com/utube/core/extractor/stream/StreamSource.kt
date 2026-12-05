package com.utube.core.extractor.stream

import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.model.ResolvedVideo

/**
 * One way of turning a video id into details + streams (NewPipeExtractor today; Piped/Invidious
 * proxy, a custom InnerTube client later). Sources are tried in order by [FallbackStreamResolver].
 */
interface StreamSource {
    /** Stable, short identifier used in logs and in the research breakage log. */
    val name: String

    /** False to skip this source for now (e.g. a fallback the user hasn't turned on). */
    suspend fun isEnabled(): Boolean = true

    /** @throws ExtractorException on any failure. */
    suspend fun resolve(videoId: String): ResolvedVideo
}
