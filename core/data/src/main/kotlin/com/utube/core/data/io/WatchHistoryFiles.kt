package com.utube.core.data.io

import com.utube.core.extractor.YouTubeIds
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** One video from an imported watch history. */
data class ImportedWatch(
    val videoId: String,
    val title: String,
    val channelName: String?,
    val channelId: String?,
    val watchedAt: Instant,
)

/**
 * Google Takeout's YouTube watch history: `YouTube and YouTube Music/history/watch-history.json`
 * (or `.html`, Takeout's default). Ads ("From Google Ads"), YouTube Music plays, and removed or
 * private videos (no title) are skipped. A video watched several times keeps its latest time.
 */
object WatchHistoryFiles {

    class UnsupportedFormatException : IllegalArgumentException("Not a Takeout watch-history.json or watch-history.html file")

    /** At most this many of the most recent videos are kept; older history adds little. */
    const val MAX_ENTRIES = 5_000

    fun parse(content: String, zone: ZoneId = ZoneId.systemDefault(), now: Instant = Instant.now()): List<ImportedWatch> {
        val text = content.removePrefix("\uFEFF").trim()
        val entries = when {
            text.startsWith("[") -> parseJson(text)
            text.contains("<html", ignoreCase = true) || text.contains("outer-cell") -> parseHtml(text, zone, now)
            else -> throw UnsupportedFormatException()
        }
        return entries
            .groupBy { it.videoId }
            .map { (_, watches) -> watches.maxBy { it.watchedAt } }
            .sortedByDescending { it.watchedAt }
            .take(MAX_ENTRIES)
    }

    private fun parseJson(text: String): List<ImportedWatch> {
        val root = runCatching { Json.parseToJsonElement(text) as? JsonArray }.getOrNull() ?: throw UnsupportedFormatException()
        return root.mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            if (item.string("header") == "YouTube Music") return@mapNotNull null
            val details = (item["details"] as? JsonArray).orEmpty()
            if (details.any { (it as? JsonObject)?.string("name")?.contains("Google Ads") == true }) return@mapNotNull null
            val videoId = item.string("titleUrl")?.let(YouTubeIds::extractVideoId) ?: return@mapNotNull null
            val title = cleanTitle(item.string("title")) ?: return@mapNotNull null
            val channel = (item["subtitles"] as? JsonArray)?.firstOrNull() as? JsonObject
            val time = item.string("time")?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return@mapNotNull null
            ImportedWatch(videoId, title, channel?.string("name"), YouTubeIds.extractChannelId(channel?.string("url")), time)
        }
    }

    /**
     * The HTML export has one `outer-cell` block per entry. Its date is written in the account's
     * language; English dates are read, others fall back to the file's (newest-first) order.
     */
    private fun parseHtml(text: String, zone: ZoneId, now: Instant): List<ImportedWatch> {
        val blocks = text.split("outer-cell").drop(1)
        return blocks.mapIndexedNotNull { index, block ->
            if ("Google Ads" in block) return@mapIndexedNotNull null
            if (HTML_HEADER.find(block)?.groupValues?.get(1)?.trim() == "YouTube Music") return@mapIndexedNotNull null
            val video = HTML_VIDEO.find(block) ?: return@mapIndexedNotNull null
            val videoId = YouTubeIds.extractVideoId(decode(video.groupValues[1])) ?: return@mapIndexedNotNull null
            val title = cleanTitle(decode(video.groupValues[2])) ?: return@mapIndexedNotNull null
            val after = block.substring(video.range.last + 1)
            val channel = HTML_CHANNEL.find(after)?.takeIf { it.range.first < CHANNEL_WINDOW }
            val watchedAt = HTML_DATE.find(after)?.let { parseHtmlDate(it.value, zone) } ?: now.minusSeconds(index * 60L)
            ImportedWatch(
                videoId = videoId,
                title = title,
                channelName = channel?.groupValues?.get(2)?.let(::decode),
                channelId = channel?.groupValues?.get(1)?.let { YouTubeIds.extractChannelId(decode(it)) },
                watchedAt = watchedAt,
            )
        }
    }

    /** "Watched Some title" → "Some title"; null for removed videos, whose title is just the URL. */
    private fun cleanTitle(raw: String?): String? {
        val title = raw?.trim()?.removePrefix("Watched ")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return title.takeUnless { it.startsWith("http://") || it.startsWith("https://") }
    }

    private fun parseHtmlDate(raw: String, zone: ZoneId): Instant? {
        val normalized = raw.replace(' ', ' ').replace(' ', ' ').trim()
            .substringBeforeLast(' ') // drop the zone abbreviation ("IST", "GMT+05:30"); read as local time
        return runCatching { LocalDateTime.parse(normalized, HTML_DATE_FORMAT).atZone(zone).toInstant() }.getOrNull()
    }

    private fun decode(text: String): String = text
        .replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")
        .replace("&nbsp;", " ").replace("&amp;", "&")

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    private val HTML_HEADER = Regex("""mdl-typography--title">([^<]*)<""")
    private val HTML_VIDEO = Regex("""<a href="(https://www\.youtube\.com/watch\?v=[^"]+)">(.*?)</a>""")
    private val HTML_CHANNEL = Regex("""<a href="(https://www\.youtube\.com/channel/[^"]+)">(.*?)</a>""")
    private val HTML_DATE = Regex("""[A-Z][a-z]{2} \d{1,2}, \d{4}, \d{1,2}:\d{2}:\d{2}[\s  ][AP]M[\s  ][^<]+""")
    private val HTML_DATE_FORMAT = DateTimeFormatter.ofPattern("MMM d, yyyy, h:mm:ss a", Locale.ENGLISH)

    /** The channel link follows the video link closely; one further away belongs to something else. */
    private const val CHANNEL_WINDOW = 40
}
