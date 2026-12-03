package com.utube.core.extractor.stream

import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.model.ResolvedVideo

/**
 * One way of turning a video id into details + streams (NewPipeExtractor today; Piped/Invidious
 * proxies or a custom InnerTube client later). Sources are tried in order by [FallbackStreamResolver].
 */
interface StreamSource {
    /** Stable, short identifier used in logs and in the research breakage log. */
    val name: String

    /** @throws ExtractorException on any failure. */
    suspend fun resolve(videoId: String): ResolvedVideo
}
