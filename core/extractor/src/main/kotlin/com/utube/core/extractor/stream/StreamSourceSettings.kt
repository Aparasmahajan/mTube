package com.utube.core.extractor.stream

/** User settings the stream sources read. Bound in `core:data` from the user's preferences. */
fun interface StreamSourceSettings {
    /** Whether the Piped fallback ([com.utube.core.extractor.piped.PipedStreamSource]) may be used. */
    suspend fun pipedFallbackEnabled(): Boolean
}
