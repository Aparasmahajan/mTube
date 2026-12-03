package com.utube.core.extractor

import com.utube.core.extractor.model.SourceFailure

enum class UnavailableReason(
    /** True when trying another source can't help, because the content itself is off-limits. */
    val isTerminal: Boolean,
) {
    PRIVATE(true),
    PAID(true),
    REMOVED(true),
    UPCOMING(true),
    UNSUPPORTED(true),
    AGE_RESTRICTED(false),
    GEO_BLOCKED(false),
    OTHER(false),
}

/** Every failure from `core:extractor` is one of these, never a raw library exception. */
sealed class ExtractorException(message: String, cause: Throwable? = null) : Exception(message, cause) {

    /** When true, the fallback chain stops instead of trying the next source. */
    abstract val isTerminal: Boolean

    class ContentUnavailable(
        val reason: UnavailableReason,
        message: String,
        cause: Throwable? = null,
    ) : ExtractorException(message, cause) {
        override val isTerminal get() = reason.isTerminal
    }

    /** YouTube asked for a captcha or a "confirm you're not a bot" sign-in. */
    class BotCheck(message: String, cause: Throwable? = null) : ExtractorException(message, cause) {
        override val isTerminal get() = false
    }

    /** A signed-in request came back signed out: the account's cookies expired or were revoked. */
    class SignedOut(message: String = "The YouTube sign-in has expired") : ExtractorException(message) {
        override val isTerminal get() = true
    }

    class Network(message: String, cause: Throwable? = null) : ExtractorException(message, cause) {
        override val isTerminal get() = false
    }

    /** The response didn't look like we expected. Usually means YouTube changed something. */
    class ParsingFailed(message: String, cause: Throwable? = null) : ExtractorException(message, cause) {
        override val isTerminal get() = false
    }

    class NoPlayableStreams(videoId: String) : ExtractorException("No playable streams for $videoId") {
        override val isTerminal get() = false
    }

    class AllSourcesFailed(
        videoId: String,
        val failures: List<SourceFailure>,
    ) : ExtractorException(
        "All stream sources failed for $videoId: " +
            failures.joinToString { "${it.source}: ${it.error.message}" },
        failures.lastOrNull()?.error,
    ) {
        override val isTerminal get() = true
    }
}
