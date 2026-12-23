package com.utube.core.extractor.model

/**
 * Small preview frames of a video, for the seek bar. YouTube publishes them as sprite sheets:
 * each of [urls] is a grid of [columns] × [rows] frames, one every [frameDurationMs].
 */
data class Storyboard(
    val urls: List<String>,
    val frameWidth: Int,
    val frameHeight: Int,
    val columns: Int,
    val rows: Int,
    val totalCount: Int,
    val frameDurationMs: Int,
) {
    /** Where one frame is: the sheet and the frame's top left corner in it. */
    data class Frame(val url: String, val left: Int, val top: Int)

    fun frameAt(positionMs: Long): Frame? {
        if (frameDurationMs <= 0 || columns <= 0 || rows <= 0 || totalCount <= 0) return null
        val index = (positionMs.coerceAtLeast(0) / frameDurationMs).coerceAtMost(totalCount - 1L).toInt()
        val perSheet = columns * rows
        val url = urls.getOrNull(index / perSheet) ?: return null
        val cell = index % perSheet
        return Frame(url, left = cell % columns * frameWidth, top = cell / columns * frameHeight)
    }
}
