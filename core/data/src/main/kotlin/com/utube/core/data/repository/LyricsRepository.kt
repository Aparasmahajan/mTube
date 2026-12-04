package com.utube.core.data.repository

import com.utube.core.data.lyrics.CachedLyrics
import com.utube.core.data.lyrics.LrcParser
import com.utube.core.data.lyrics.LyricsCache
import com.utube.core.data.model.Lyrics
import com.utube.core.data.model.LyricsQuery
import com.utube.core.extractor.music.MusicExtractor
import com.utube.core.integrations.LrcLibClient
import com.utube.core.integrations.LrcLibLyrics
import javax.inject.Inject
import kotlinx.coroutines.CancellationException

interface LyricsRepository {
    /**
     * Lyrics for a song, preferring synced ones; null when no source has any. Throws when every
     * source failed, so the caller can offer a retry instead of saying there are none.
     */
    suspend fun lyrics(query: LyricsQuery): Lyrics?
}

/**
 * Looks up lyrics in order of usefulness:
 * 1. LrcLib synced lyrics, matched by title, first artist, album and length.
 * 2. YouTube Music's own lyrics tab (unsynced, but licensed and usually present).
 * 3. LrcLib plain lyrics, or its "instrumental" flag.
 *
 * Answers are cached on disk, including "none" for a week. An answer is only cached when every
 * source replied, so a song looked up offline is tried again later.
 */
internal class DefaultLyricsRepository @Inject constructor(
    private val lrcLib: LrcLibClient,
    private val music: MusicExtractor,
    private val cache: LyricsCache,
) : LyricsRepository {

    /** Test hook. */
    internal var clock: () -> Long = System::currentTimeMillis

    override suspend fun lyrics(query: LyricsQuery): Lyrics? {
        cache.read(query.videoId)?.let { cached ->
            if (cached.lyrics != null || clock() - cached.savedAtMs < NOT_FOUND_TTL_MS) return cached.lyrics
        }

        var failure: Exception? = null
        val lrc = attempt({ failure = failure ?: it }) {
            lrcLib.find(cleanTitle(query.title), firstArtist(query.artists), query.album, query.durationSeconds)
        }
        lrc?.synced?.let(LrcParser::parse)?.takeIf { it.isNotEmpty() }?.let { lines ->
            return remember(query, Lyrics.Synced(lines, LRCLIB))
        }

        val youTube = attempt({ failure = failure ?: it }) { music.lyrics(query.videoId) }
        val found = youTube?.let { Lyrics.Plain(it.text, it.source) } ?: lrc?.fallback()
        val error = failure
        return when {
            error == null -> remember(query, found)
            found != null -> found
            else -> throw error
        }
    }

    private suspend fun remember(query: LyricsQuery, lyrics: Lyrics?): Lyrics? {
        cache.write(query.videoId, CachedLyrics(lyrics, clock()))
        return lyrics
    }

    private fun LrcLibLyrics.fallback(): Lyrics? =
        plain?.let { Lyrics.Plain(it, LRCLIB) } ?: Lyrics.Instrumental(LRCLIB).takeIf { instrumental }

    private inline fun <T> attempt(onError: (Exception) -> Unit, block: () -> T?): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        onError(e)
        null
    }

    internal companion object {
        const val LRCLIB = "LRCLIB"
        const val NOT_FOUND_TTL_MS = 7L * 24 * 60 * 60 * 1000

        private val VIDEO_TAGS = Regex(
            """\s*[(\[](?:[^)\]]*\b(?:official|video|audio|lyrics?|visuali[sz]er|mv|hd|4k)\b[^)\]]*)[)\]]""",
            RegexOption.IGNORE_CASE,
        )
        private val FEATURING = Regex("""\s*[(\[]?\s*\b(?:feat|ft)\.?\s[^)\]]*[)\]]?""", RegexOption.IGNORE_CASE)
        // Not "&": it is as often part of one name ("Simon & Garfunkel") as a separator.
        private val ARTIST_SEPARATORS = Regex("""\s*(?:,|\bfeat\.?\s|\bft\.?\s)\s*""", RegexOption.IGNORE_CASE)

        /** Drops video tags and featured artists: "Song (Official Video) [feat. B]" → "Song". */
        fun cleanTitle(title: String): String =
            title.replace(VIDEO_TAGS, "").replace(FEATURING, "").trim().ifEmpty { title }

        /** LrcLib lists the main artist only. */
        fun firstArtist(artists: String): String =
            artists.split(ARTIST_SEPARATORS).firstOrNull { it.isNotBlank() }?.trim() ?: artists
    }
}
