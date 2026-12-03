package com.utube.core.player

/** A part of the current video to jump over (a SponsorBlock segment), in milliseconds. */
data class SkipRange(val startMs: Long, val endMs: Long, val category: String)

/** Emitted after the player jumped over [range] of [videoId]. */
data class SkipEvent(val videoId: String, val range: SkipRange)

/**
 * The range to skip when playback is at [positionMs], if any. Positions in the last
 * [MIN_REMAINING_MS] of a range are left alone: seeking there would be pointless, and it keeps
 * a seek landing exactly on `endMs` from bouncing.
 */
internal fun List<SkipRange>.skipAt(positionMs: Long): SkipRange? =
    firstOrNull { positionMs >= it.startMs && positionMs < it.endMs - MIN_REMAINING_MS }

private const val MIN_REMAINING_MS = 500L
