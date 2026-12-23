package com.utube.core.extractor.model

/** One caption line, on screen from [startMs] until [endMs]. */
data class CaptionCue(val startMs: Long, val endMs: Long, val text: String)

/** The caption on screen at [positionMs]; the last two when auto-generated lines roll over each other. */
fun List<CaptionCue>.textAt(positionMs: Long): String? =
    filter { positionMs >= it.startMs && positionMs < it.endMs }
        .takeLast(2)
        .joinToString("\n") { it.text }
        .ifBlank { null }
