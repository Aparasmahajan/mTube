package com.utube.core.player.music

/** The music fades out over this long before the sleep timer pauses it. */
internal const val SLEEP_FADE_MS = 8_000L

/** The volume (0–1) with [leftMs] to go on the sleep timer. */
internal fun sleepVolume(leftMs: Long): Float = (leftMs.toFloat() / SLEEP_FADE_MS).coerceIn(0f, 1f)
