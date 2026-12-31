package com.utube.core.data.io

import com.utube.core.data.model.ImportList
import com.utube.core.data.model.ImportSong
import com.utube.core.extractor.YouTubeIds
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Playlists from other apps:
 * - Google Takeout: `YouTube and YouTube Music/playlists/<name>-videos.csv` (`Video ID,…`; the header is translated),
 * - Spotify's "Download your data": `Playlist1.json`, `Playlist2.json`… and the liked songs in `YourLibrary.json`,
 * - CSVs with a column of titles, as Exportify, TuneMyMusic and the like write them.
 * A `.zip` is looked through for all of these, so a download can be used as it comes.
 */
object PlaylistFiles {

    class UnsupportedFormatException : IllegalArgumentException("No playlists in this file")

    /** [fileName] names the playlist where the file itself doesn't. Reads [input] to its end but doesn't close it. */
    fun read(input: InputStream, fileName: String): List<ImportList> {
        val start = ByteArray(ZIP_START.size)
        var read = 0
        while (read < start.size) read += input.read(start, read, start.size - read).also { if (it < 0) return unsupported() }
        val whole = java.io.SequenceInputStream(start.inputStream(), input)
        val lists = if (start.contentEquals(ZIP_START)) readZip(whole) else parse(whole.text(), fileName)
        return lists.filter { it.songs.isNotEmpty() }.ifEmpty { unsupported() }
    }

    private fun unsupported(): Nothing = throw UnsupportedFormatException()

    private fun readZip(input: InputStream): List<ImportList> {
        val lists = mutableListOf<ImportList>()
        val zip = ZipInputStream(input)
        while (true) {
            val entry = zip.nextEntry ?: break
            val name = entry.name.substringAfterLast('/')
            if (entry.isDirectory || !(name.endsWith(".csv", ignoreCase = true) || SPOTIFY_FILE.matches(name))) continue
            // Everything else in there (subscriptions, comments…) is no playlist, which is fine.
            lists += try {
                parse(zip.text(), name)
            } catch (e: UnsupportedFormatException) {
                emptyList()
            }
        }
        return lists
    }

    internal fun parse(content: String, fileName: String): List<ImportList> {
        val text = content.removePrefix("\uFEFF").trim()
        return if (text.startsWith("{")) parseSpotify(text) else parseCsv(text, listName(fileName))
    }

    private fun parseSpotify(text: String): List<ImportList> {
        val root = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: unsupported()
        val playlists = root["playlists"] as? JsonArray
        if (playlists != null) {
            return playlists.map { playlist ->
                val songs = (playlist["items"] as? JsonArray).orEmpty().mapNotNull { item ->
                    // Episodes have neither; songs from the listener's own files are "local".
                    val track = item["track"] as? JsonObject ?: item["localTrack"] as? JsonObject
                    song(track["trackName"].text, track["artistName"].text)
                }
                ImportList(playlist["name"].text ?: "Spotify", songs)
            }
        }
        val liked = root["tracks"] as? JsonArray ?: unsupported()
        return listOf(ImportList(LIKED_SONGS, liked.mapNotNull { song(it["track"].text, it["artist"].text) }))
    }

    private fun song(title: String?, artists: String?) = title?.let { ImportSong(it, artists.orEmpty()) }

    private fun parseCsv(text: String, fileName: String): List<ImportList> {
        val rows = Csv.rows(text)
        val header = rows.firstOrNull()?.map { it.trim().lowercase() } ?: unsupported()
        fun column(vararg names: String) = names.firstNotNullOfOrNull { name -> header.indexOf(name).takeIf { it >= 0 } }
        val title = column("track name", "song title", "song name", "track title", "title", "track", "song", "name")
        val artist = column("artist name(s)", "artist name", "artist names", "artists", "artist", "artist name 1")
        val length = header.indexOfFirst { "duration" in it }.takeIf { it >= 0 }
        val list = column("playlist name", "playlist")

        val ids = rows.count { YouTubeIds.isVideoId(it.first().trim()) }
        // Takeout's headers are in the account's language (and older files start with a few lines about the
        // playlist), so its files are known by the ids.
        if (ids > 0 && ids >= (rows.size - OLD_TAKEOUT_LINES).coerceAtLeast(1)) {
            val songs = rows.filter { YouTubeIds.isVideoId(it.first().trim()) }
                .map { ImportSong(it.at(title).orEmpty(), it.at(artist).orEmpty(), videoId = it.first().trim()) }
            return listOf(ImportList(fileName, songs))
        }
        if (title == null || (artist == null && header.size > 1)) unsupported()
        return rows.drop(1).groupBy { it.at(list) ?: fileName }.map { (name, songs) ->
            ImportList(name, songs.mapNotNull { row -> song(row.at(title), row.at(artist))?.copy(durationSeconds = row.at(length)?.let(::seconds)) })
        }
    }

    private fun List<String>.at(column: Int?): String? = column?.let(::getOrNull)?.trim()?.ifEmpty { null }

    /** Milliseconds, seconds or m:ss. */
    private fun seconds(text: String): Int? {
        if (':' in text) return text.split(':').fold(0 as Int?) { sum, part -> part.trim().toIntOrNull()?.let { (sum ?: return null) * 60 + it } }
        val number = text.toDoubleOrNull() ?: return null
        return (if (number >= LEAST_MS) number / 1000 else number).toInt()
    }

    /** "road_trip.csv" and "Road trip-videos.csv" are both "Road trip"-like names. */
    private fun listName(fileName: String) = fileName.substringBeforeLast('.').removeSuffix("-videos").replace('_', ' ').trim().ifEmpty { "Playlist" }

    private operator fun JsonElement?.get(key: String): JsonElement? = (this as? JsonObject)?.get(key)
    private val JsonElement?.text: String? get() = (this as? JsonPrimitive)?.contentOrNull?.trim()?.ifEmpty { null }

    private fun InputStream.text(): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = read(buffer)
            if (count < 0) return out.toString("UTF-8")
            out.write(buffer, 0, count)
            if (out.size() > MAX_BYTES) unsupported()
        }
    }

    private val ZIP_START = byteArrayOf('P'.code.toByte(), 'K'.code.toByte(), 3, 4)
    private val SPOTIFY_FILE = Regex("""(Playlist\d*|YourLibrary)\.json""", RegexOption.IGNORE_CASE)
    private const val LIKED_SONGS = "Liked songs"
    private const val OLD_TAKEOUT_LINES = 4
    private const val LEAST_MS = 10_000

    /** Far beyond any playlist; keeps a wrong file from filling the memory. */
    private const val MAX_BYTES = 20 * 1024 * 1024
}
