package com.utube.core.integrations

/** How good a file from another source is, worst first. */
enum class FreeQuality(val label: String) { MP3_320("MP3 320"), FLAC("FLAC"), FLAC_24("FLAC 24-bit") }

/** A song that its artist or label lets anyone listen to, at a better quality than YouTube's. */
data class FreeTrack(
    val title: String,
    val artists: String,
    val durationSeconds: Int?,
    val url: String,
    val quality: FreeQuality,
    /** Who provides it, and the page to credit it with. */
    val source: String,
    val page: String,
    /** Whether the source lets apps keep a copy. */
    val canSave: Boolean,
)
