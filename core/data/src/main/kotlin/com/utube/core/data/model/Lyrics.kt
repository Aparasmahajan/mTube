package com.utube.core.data.model

/** Lyrics for one song. [source] names where they came from, e.g. "LRCLIB" or "Musixmatch". */
sealed interface Lyrics {
    val source: String?

    /** Time-stamped lines, sorted by start time. */
    data class Synced(val lines: List<LyricLine>, override val source: String?) : Lyrics

    data class Plain(val text: String, override val source: String?) : Lyrics

    data class Instrumental(override val source: String?) : Lyrics
}

/** A line shown from [startMs]; an empty [text] marks an instrumental gap. */
data class LyricLine(val startMs: Long, val text: String)

/** The line playing at [positionMs]: the last one already started, or -1 before the first. */
fun List<LyricLine>.indexAt(positionMs: Long): Int {
    var low = 0
    var high = lastIndex
    var found = -1
    while (low <= high) {
        val mid = (low + high) ushr 1
        if (this[mid].startMs <= positionMs) {
            found = mid
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    return found
}

/** What's known about a song when looking up its lyrics. */
data class LyricsQuery(
    val videoId: String,
    val title: String,
    /** Display credit, e.g. "Daft Punk, Julian Casablancas". */
    val artists: String,
    val album: String? = null,
    val durationSeconds: Int? = null,
)
