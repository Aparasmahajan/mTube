package com.utube.core.player.music

import kotlin.math.pow

/**
 * The player volume (0–1) that brings a song [loudnessDb] dB above YouTube's reference level down
 * to it. Quieter songs play as they are, as on YouTube Music: there's no boosting, so nothing
 * clips.
 */
internal fun normalizedVolume(loudnessDb: Double?): Float =
    if (loudnessDb == null || loudnessDb <= 0.0) 1f else 10.0.pow(-loudnessDb / 20).toFloat().coerceAtLeast(MIN_VOLUME)

/** Never quieter than this (about −20 dB), whatever a bad loudness value says. */
private const val MIN_VOLUME = 0.1f
