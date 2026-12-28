package com.utube.core.player.music

import android.util.Log
import com.utube.core.extractor.music.MusicExtractor
import com.utube.core.extractor.music.MusicItem
import com.utube.core.extractor.music.MusicSearchFilter
import com.utube.core.extractor.music.artistsText
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlinx.coroutines.CancellationException

/**
 * Finds the music video of a song. YouTube Music pairs them only for signed-in accounts, so this
 * searches its videos and takes one only when title, artist and length agree.
 */
@Singleton
internal class MusicVideoFinder @Inject constructor(private val music: MusicExtractor) {

    /** Main thread only. Songs without a video are remembered too. */
    private val found = HashMap<String, String?>()

    /** The id of [track]'s video, or null when it has none (or it can't be looked up now). */
    suspend fun find(track: MusicTrack): String? {
        if (track.isVideo) return track.videoId
        if (track.videoId in found) return found[track.videoId]
        val results = try {
            music.search("${track.title} ${track.artists}", MusicSearchFilter.VIDEOS)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("MusicVideo", "Video search failed for ${track.videoId}", e)
            return null
        }
        if (found.size > CACHE_SIZE) found.clear()
        return pickVideo(track, results.sections.flatMap { it.items }.filterIsInstance<MusicItem.Song>())?.videoId
            .also { found[track.videoId] = it }
    }

    private companion object {
        const val CACHE_SIZE = 300
    }
}

/** The first of [candidates] that is [track] itself: not a cover, a live version or another song. */
internal fun pickVideo(track: MusicTrack, candidates: List<MusicItem.Song>): MusicItem.Song? {
    val title = track.title.simplified()
    if (title.isEmpty()) return null
    val artists = track.artists.split(',', '&').map { it.simplified() }.filter { it.isNotEmpty() }
    return candidates.firstOrNull { candidate ->
        val text = " ${candidate.title} ${candidate.artistsText} ".lowercase()
        val credits = "${candidate.title} ${candidate.artistsText}".simplified(keepBrackets = true)
        val length = track.durationSeconds
        val candidateLength = candidate.durationSeconds
        " $title " in " ${candidate.title.simplified()} " &&
            (artists.isEmpty() || artists.any { " $it " in " $credits " }) &&
            OTHER_VERSIONS.none { it.containsMatchIn(text) && !it.containsMatchIn(track.title.lowercase()) } &&
            (length == null || candidateLength == null || abs(length - candidateLength) <= MAX_LENGTH_DIFFERENCE)
    }
}

/** Lower case words only; without [keepBrackets], also without "(feat. …)", "[Official Video]" and the like. */
private fun String.simplified(keepBrackets: Boolean = false): String {
    val text = if (keepBrackets) this else BRACKETS.replace(this, " ").ifBlank { this }
    return NOT_WORDS.replace(text.lowercase(), " ").trim()
}

private val BRACKETS = Regex("""\([^)]*\)|\[[^]]*]""")
private val NOT_WORDS = Regex("""[^\p{L}\p{M}\p{N}]+""")
private val OTHER_VERSIONS = listOf("cover", "karaoke", "live", "remix", "reaction", "instrumental", "sped up", "slowed", "nightcore")
    .map { Regex("""\b$it\b""") }

/** Seconds. Videos often have an intro or an outro the song lacks. */
private const val MAX_LENGTH_DIFFERENCE = 60
