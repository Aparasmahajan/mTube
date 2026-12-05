package com.utube.core.extractor.piped

import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.model.AudioFormat
import com.utube.core.extractor.model.AudioTrackKind
import com.utube.core.extractor.model.ByteRange
import com.utube.core.extractor.model.ChannelRef
import com.utube.core.extractor.model.Chapter
import com.utube.core.extractor.model.Delivery
import com.utube.core.extractor.model.ResolvedVideo
import com.utube.core.extractor.model.StreamSet
import com.utube.core.extractor.model.SubtitleTrack
import com.utube.core.extractor.model.TextFormat
import com.utube.core.extractor.model.Thumbnail
import com.utube.core.extractor.model.VideoDetails
import com.utube.core.extractor.model.VideoFormat
import com.utube.core.extractor.model.VideoSummary
import com.utube.core.extractor.music.get
import com.utube.core.extractor.music.list
import com.utube.core.extractor.music.string
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull

/** Maps Piped's `/streams/{id}` JSON into the app's models. Every field may be missing. */
internal object PipedParser {

    fun resolvedVideo(videoId: String, json: JsonElement, source: String): ResolvedVideo {
        json["error"].string?.let { error ->
            throw ExtractorException.ParsingFailed("Piped error for $videoId: ${json["message"].string ?: error}")
        }
        val title = json["title"].string ?: throw ExtractorException.ParsingFailed("Piped sent no title for $videoId")
        val durationMs = json["duration"].long?.takeIf { it > 0 }?.times(1000)

        val video = json["videoStreams"].list.mapNotNull { it.videoFormat(durationMs) }
            .sortedWith(compareByDescending<VideoFormat> { it.height ?: 0 }.thenByDescending { it.fps ?: 0 }.thenByDescending { it.bitrate ?: 0 })
        val streams = StreamSet(
            videoOnly = video.filter { it.isVideoOnly },
            muxed = video.filterNot { it.isVideoOnly },
            audio = json["audioStreams"].list.mapNotNull { it.audioFormat(durationMs) }.sortedByDescending { it.bitrate ?: 0 },
            dashManifestUrl = json["dash"].string,
            hlsManifestUrl = json["hls"].string,
            subtitles = json["subtitles"].list.mapNotNull { it.subtitle() },
        )

        val details = VideoDetails(
            id = videoId,
            title = title,
            description = json["description"].string.orEmpty(),
            descriptionFormat = TextFormat.HTML,
            channel = ChannelRef(
                id = json["uploaderUrl"].string.channelId(),
                name = json["uploader"].string.orEmpty(),
                avatars = json["uploaderAvatar"].string.thumbnails(),
                subscriberCount = json["uploaderSubscriberCount"].long?.takeIf { it >= 0 },
                isVerified = json["uploaderVerified"].bool == true,
            ),
            thumbnails = json["thumbnailUrl"].string.thumbnails(),
            durationSeconds = durationMs?.div(1000),
            viewCount = json["views"].long?.takeIf { it >= 0 },
            likeCount = json["likes"].long?.takeIf { it >= 0 },
            uploadDate = json["uploadDate"].string?.let(::parseDate),
            uploadedText = null,
            isLive = json["livestream"].bool == true,
            isShort = false,
            ageLimit = 0,
            category = json["category"].string,
            tags = json["tags"].list.mapNotNull { it.string },
            chapters = json["chapters"].list.mapNotNull { c ->
                Chapter(title = c["title"].string ?: return@mapNotNull null, startSeconds = c["start"].long?.toInt() ?: 0)
            },
            related = json["relatedStreams"].list.mapNotNull { it.related() },
        )
        return ResolvedVideo(details = details, streams = streams, source = source)
    }

    private fun JsonElement.videoFormat(durationMs: Long?): VideoFormat? {
        val url = this["url"].string ?: return null
        val label = this["quality"].string.orEmpty()
        return VideoFormat(
            url = url,
            itag = this["itag"].long?.toInt()?.takeIf { it > 0 },
            mimeType = this["mimeType"].string,
            codec = this["codec"].string?.takeIf { it.isNotBlank() },
            label = label,
            width = this["width"].long?.toInt()?.takeIf { it > 0 },
            height = this["height"].long?.toInt()?.takeIf { it > 0 } ?: HEIGHT.find(label)?.groupValues?.get(1)?.toIntOrNull(),
            fps = this["fps"].long?.toInt()?.takeIf { it > 0 },
            bitrate = this["bitrate"].long?.toInt()?.takeIf { it > 0 },
            contentLength = this["contentLength"].long?.takeIf { it > 0 },
            isHdr = label.contains("HDR", ignoreCase = true),
            isVideoOnly = this["videoOnly"].bool == true,
            delivery = Delivery.PROGRESSIVE,
            initRange = range("initStart", "initEnd"),
            indexRange = range("indexStart", "indexEnd"),
            durationMs = durationMs,
        )
    }

    private fun JsonElement.audioFormat(durationMs: Long?): AudioFormat? {
        val url = this["url"].string ?: return null
        val bitrate = this["bitrate"].long?.toInt()?.takeIf { it > 0 }
        return AudioFormat(
            url = url,
            itag = this["itag"].long?.toInt()?.takeIf { it > 0 },
            mimeType = this["mimeType"].string,
            codec = this["codec"].string?.takeIf { it.isNotBlank() },
            bitrate = bitrate,
            averageBitrateKbps = bitrate?.div(1000),
            contentLength = this["contentLength"].long?.takeIf { it > 0 },
            trackId = this["audioTrackId"].string,
            trackName = this["audioTrackName"].string,
            language = this["audioTrackLocale"].string,
            trackKind = when (this["audioTrackType"].string) {
                "ORIGINAL" -> AudioTrackKind.ORIGINAL
                "DUBBED" -> AudioTrackKind.DUBBED
                "DESCRIPTIVE" -> AudioTrackKind.DESCRIPTIVE
                else -> null
            },
            delivery = Delivery.PROGRESSIVE,
            initRange = range("initStart", "initEnd"),
            indexRange = range("indexStart", "indexEnd"),
            durationMs = durationMs,
        )
    }

    /** Piped sends 0/0 when a format has no range (e.g. muxed MP4). */
    private fun JsonElement.range(startKey: String, endKey: String): ByteRange? {
        val start = this[startKey].long ?: return null
        val end = this[endKey].long ?: return null
        return if (end > start) ByteRange(start, end) else null
    }

    private fun JsonElement.subtitle(): SubtitleTrack? {
        val url = this["url"].string ?: return null
        val code = this["code"].string ?: return null
        return SubtitleTrack(
            url = url,
            language = code,
            name = this["name"].string ?: code,
            mimeType = this["mimeType"].string,
            isAutoGenerated = this["autoGenerated"].bool == true,
        )
    }

    private fun JsonElement.related(): VideoSummary? {
        if (this["type"].string.let { it != null && it != "stream" }) return null
        val id = this["url"].string?.substringAfter("v=", "")?.substringBefore('&')?.takeIf { it.isNotEmpty() } ?: return null
        val duration = this["duration"].long
        return VideoSummary(
            id = id,
            title = this["title"].string ?: return null,
            channelName = this["uploaderName"].string,
            channelId = this["uploaderUrl"].string.channelId(),
            thumbnails = this["thumbnail"].string.thumbnails(),
            durationSeconds = duration?.takeIf { it > 0 },
            viewCount = this["views"].long?.takeIf { it >= 0 },
            uploadedText = this["uploadedDate"].string,
            isShort = this["isShort"].bool == true,
            isLive = duration == -1L,
            isChannelVerified = this["uploaderVerified"].bool == true,
            channelAvatars = this["uploaderAvatar"].string.thumbnails(),
        )
    }

    private fun String?.channelId(): String? = this?.substringAfter("/channel/", "")?.takeIf { it.startsWith("UC") }

    private fun String?.thumbnails(): List<Thumbnail> = if (this.isNullOrBlank()) emptyList() else listOf(Thumbnail(this, 0, 0))

    private fun parseDate(text: String): Instant? =
        runCatching { Instant.parse(text) }.getOrNull()
            ?: runCatching { LocalDate.parse(text.take(10)).atStartOfDay().toInstant(ZoneOffset.UTC) }.getOrNull()

    private val JsonElement?.long: Long? get() = (this as? JsonPrimitive)?.longOrNull
    private val JsonElement?.bool: Boolean? get() = (this as? JsonPrimitive)?.booleanOrNull

    private val HEIGHT = Regex("""(\d{3,4})p""")
}
