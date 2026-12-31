package com.utube.core.data.io

import com.utube.core.data.model.ImportSong
import com.utube.core.extractor.music.MusicItem
import com.utube.core.extractor.music.artistsText
import java.text.Normalizer
import kotlin.math.abs

/**
 * Picks the search result that is the song looked for, or none: a missing song can be added by hand, a
 * wrong one has to be noticed first. Services disagree on "(feat. …)", "- 2011 Remaster", accents and
 * who's credited, but not on what kind of recording it is (live, a remix, karaoke…).
 */
internal object SongMatcher {

    fun best(wanted: ImportSong, results: List<MusicItem.Song>): MusicItem.Song? =
        results.map { it to score(wanted, it) }.filter { it.second >= ENOUGH }.maxByOrNull { it.second }?.first

    /** Whether there's no point in looking for a better one. */
    fun isSure(wanted: ImportSong, found: MusicItem.Song): Boolean = score(wanted, found) >= if (wanted.durationSeconds == null) SURE_WITHOUT_LENGTH else SURE

    /** What to search for: extras in the title only distract. */
    fun query(song: ImportSong): String = "${mainTitle(song.title)} ${song.artists}".trim()

    internal fun score(wanted: ImportSong, found: MusicItem.Song): Double {
        if (kinds(wanted.title) != kinds(found.title)) return 0.0
        val title = titleLikeness(words(mainTitle(wanted.title)), words(mainTitle(found.title)), found.isVideo)
        // Music videos carry the artist in the title, under any channel.
        val credits = if (found.isVideo) "${found.artistsText} ${found.title}" else found.artistsText
        val artist = artistLikeness(wanted.artists, credits)
        val apart = wanted.durationSeconds?.let { a -> found.durationSeconds?.let { b -> abs(a - b) } }
        val isSameLength = apart != null && apart <= 3

        if (title < 0.6) return 0.0
        // An artist can be written in another script; then title and length have to agree.
        if (artist < ENOUGH_OF_ARTIST && !(title > 0.95 && isSameLength && isLatin(wanted.artists) != isLatin(credits))) return 0.0

        val length = when {
            apart == null -> 0.0
            isSameLength -> 1.0
            apart <= 10 -> 0.5
            apart <= 30 -> 0.0
            else -> -1.0
        }
        // Between a song and its video, the song.
        return 2 * title + 2 * artist + length - if (found.isVideo) 0.5 else 0.0
    }

    private fun titleLikeness(wanted: Set<String>, found: Set<String>, isVideo: Boolean): Double {
        if (wanted.isEmpty() || found.isEmpty()) return 0.0
        val shared = wanted.count { it in found }.toDouble()
        return if (isVideo) shared / wanted.size else 2 * shared / (wanted.size + found.size)
    }

    /** The best any one of the artists does: which of them are credited differs. */
    private fun artistLikeness(wanted: String, credits: String): Double {
        val found = words(credits)
        // "The" says nothing, unless it's all there is.
        val names = wanted.split(ARTIST_SEPARATOR).map { name -> words(name).let { (it - "the").ifEmpty { it } } }.filter { it.isNotEmpty() }
        if (names.isEmpty() || found.isEmpty()) return ENOUGH_OF_ARTIST
        return names.maxOf { name -> name.count { it in found }.toDouble() / name.size }
    }

    private fun isLatin(text: String) = text.any { it.isLetter() && Character.UnicodeScript.of(it.code) == Character.UnicodeScript.LATIN }

    private fun kinds(title: String): Set<String> = words(title.replace(SAME_MIX, " ")).mapNotNullTo(HashSet()) { KINDS[it] }

    private fun mainTitle(title: String): String {
        val main = title.replace(EXTRA_IN_BRACKETS, " ").replace(EXTRA_AFTER_DASH, " ").trim()
        return main.ifEmpty { title }
    }

    private fun words(text: String): Set<String> {
        val plain = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(LATIN_ACCENTS, "").replace("&", " and ").replace(APOSTROPHES, "")
        return WORD.findAll(Normalizer.normalize(plain, Normalizer.Form.NFC)).mapTo(LinkedHashSet()) { it.value }
    }

    /** Perfect agreement is 5 with a length, 4 without. */
    private const val ENOUGH = 2.6
    private const val SURE = 4.4
    private const val SURE_WITHOUT_LENGTH = 3.5

    /** One word of two isn't. */
    private const val ENOUGH_OF_ARTIST = 0.6

    private const val EXTRA = """\b(?:feat|ft|featuring|with|from|remaster(?:ed)?|version|edit|mono|stereo|deluxe|explicit|official|lyrics?|audio|video|(?:original|radio|album) mix)\b"""
    private val EXTRA_IN_BRACKETS = Regex("""[(\[][^)\]]*$EXTRA[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
    private val EXTRA_AFTER_DASH = Regex("""\s[-–]\s[^-–]*$EXTRA.*$""", RegexOption.IGNORE_CASE)

    /** These are the song itself, not a remix of it. */
    private val SAME_MIX = Regex("""\b(?:original|radio|album) mix\b""", RegexOption.IGNORE_CASE)
    private val ARTIST_SEPARATOR = Regex(""",|;|&|\bfeat\.?|\bft\.?|\band\b|\bx\b""", RegexOption.IGNORE_CASE)
    private val APOSTROPHES = Regex("['’`]")

    /** Only these: in other scripts such marks are vowels. */
    private val LATIN_ACCENTS = Regex("[\u0300-\u036f]")
    private val WORD = Regex("""[\p{L}\p{N}\p{M}]+""")

    private val KINDS = listOf(
        "live", "remix", "karaoke", "cover", "instrumental", "acoustic", "slowed", "nightcore", "extended", "tribute", "demo", "lofi", "8d", "mashup", "rerecorded",
    ).associateWith { it } + mapOf("unplugged" to "acoustic", "sped" to "nightcore", "mix" to "remix", "covers" to "cover", "recorded" to "rerecorded", "taylors" to "rerecorded")
}
