package com.utube.core.extractor.newpipe

import com.utube.core.extractor.YouTubeIds
import com.utube.core.extractor.model.AudioFormat
import com.utube.core.extractor.model.AudioTrackKind
import com.utube.core.extractor.model.ByteRange
import com.utube.core.extractor.model.ChannelRef
import com.utube.core.extractor.model.ChannelSummary
import com.utube.core.extractor.model.Chapter
import com.utube.core.extractor.model.Comment
import com.utube.core.extractor.model.Delivery
import com.utube.core.extractor.model.PageToken
import com.utube.core.extractor.model.PlaylistSummary
import com.utube.core.extractor.model.SearchItem
import com.utube.core.extractor.model.Storyboard
import com.utube.core.extractor.model.StreamSet
import com.utube.core.extractor.model.SubtitleTrack
import com.utube.core.extractor.model.TextFormat
import com.utube.core.extractor.model.Thumbnail
import com.utube.core.extractor.model.VideoDetails
import com.utube.core.extractor.model.VideoFormat
import com.utube.core.extractor.model.VideoSummary
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.comments.CommentsInfoItem
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.services.youtube.ItagItem
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.Description
import org.schabi.newpipe.extractor.stream.Frameset
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.SubtitlesStream
import org.schabi.newpipe.extractor.stream.VideoStream

// NewPipe uses -1 (and sometimes 0) for "unknown"; the public models use null instead.
private val ISO_DATE = Regex("^\\d{4}-\\d{2}-\\d{2}T")

private fun Long.known(): Long? = takeIf { it >= 0 }
private fun Int.positive(): Int? = takeIf { it > 0 }
private fun Long.positive(): Long? = takeIf { it > 0 }
private fun String?.nonBlank(): String? = this?.takeIf { it.isNotBlank() }

/** "1080p60 HDR" → height 1080, fps 60. Used when the itag metadata is missing. */
private val RESOLUTION = Regex("""(\d{2,4})p(\d{2,3})?""")

/** NewPipe reports missing ranges as -1. */
private fun byteRange(start: Int, end: Int): ByteRange? =
    if (start >= 0 && end > start) ByteRange(start.toLong(), end.toLong()) else null

private fun ItagItem?.initRange(): ByteRange? = this?.let { byteRange(it.initStart, it.initEnd) }
private fun ItagItem?.indexRange(): ByteRange? = this?.let { byteRange(it.indexStart, it.indexEnd) }
private fun ItagItem?.durationMs(): Long? = this?.approxDurationMs?.positive()

internal val VIDEO_ORDER: Comparator<VideoFormat> =
    compareByDescending<VideoFormat> { it.height ?: 0 }
        .thenByDescending { it.fps ?: 0 }
        .thenByDescending { it.bitrate ?: 0 }

internal val AUDIO_ORDER: Comparator<AudioFormat> =
    compareByDescending<AudioFormat> { it.bitrate ?: ((it.averageBitrateKbps ?: 0) * 1000) }

internal fun List<Image>.toThumbnails(): List<Thumbnail> =
    map { Thumbnail(url = it.url, width = it.width.coerceAtLeast(0), height = it.height.coerceAtLeast(0)) }

private fun StreamType?.isLive(): Boolean =
    this == StreamType.LIVE_STREAM || this == StreamType.AUDIO_LIVE_STREAM

private fun DeliveryMethod?.toDelivery(): Delivery = when (this) {
    DeliveryMethod.PROGRESSIVE_HTTP -> Delivery.PROGRESSIVE
    DeliveryMethod.DASH -> Delivery.DASH
    DeliveryMethod.HLS -> Delivery.HLS
    else -> Delivery.OTHER
}

private fun Description?.format(): TextFormat = when (this?.type()) {
    Description.Type.HTML -> TextFormat.HTML
    Description.Type.MARKDOWN -> TextFormat.MARKDOWN
    else -> TextFormat.PLAIN
}

internal fun VideoStream.toVideoFormat(): VideoFormat? {
    if (!isUrl) return null
    // VideoStream also has deprecated public fields with these names; call the getters explicitly.
    val label = getResolution()
    val parsed = RESOLUTION.find(label)?.groupValues
    return VideoFormat(
        url = content,
        itag = itag.positive(),
        mimeType = format?.mimeType,
        codec = codec.nonBlank(),
        label = label,
        width = width.positive(),
        height = height.positive() ?: parsed?.get(1)?.toIntOrNull(),
        fps = fps.positive() ?: parsed?.get(2)?.toIntOrNull(),
        bitrate = bitrate.positive(),
        contentLength = itagItem?.contentLength?.positive(),
        isHdr = label.contains("HDR", ignoreCase = true),
        isVideoOnly = isVideoOnly(),
        delivery = deliveryMethod.toDelivery(),
        initRange = itagItem.initRange(),
        indexRange = itagItem.indexRange(),
        durationMs = itagItem.durationMs(),
    )
}

internal fun AudioStream.toAudioFormat(): AudioFormat? {
    if (!isUrl) return null
    return AudioFormat(
        url = content,
        itag = itag.positive(),
        mimeType = format?.mimeType,
        codec = codec.nonBlank(),
        bitrate = bitrate.positive(),
        averageBitrateKbps = averageBitrate.positive(),
        contentLength = itagItem?.contentLength?.positive(),
        trackId = audioTrackId.nonBlank(),
        trackName = audioTrackName.nonBlank(),
        language = audioLocale?.toLanguageTag(),
        trackKind = when (audioTrackType) {
            AudioTrackType.ORIGINAL -> AudioTrackKind.ORIGINAL
            AudioTrackType.DUBBED -> AudioTrackKind.DUBBED
            AudioTrackType.DESCRIPTIVE -> AudioTrackKind.DESCRIPTIVE
            else -> null
        },
        delivery = deliveryMethod.toDelivery(),
        sampleRate = itagItem?.sampleRate?.positive(),
        channels = itagItem?.audioChannels?.positive(),
        initRange = itagItem.initRange(),
        indexRange = itagItem.indexRange(),
        durationMs = itagItem.durationMs(),
    )
}

internal fun SubtitlesStream.toSubtitleTrack(): SubtitleTrack? {
    if (!isUrl) return null
    return SubtitleTrack(
        url = content,
        language = languageTag,
        name = displayLanguageName.nonBlank() ?: languageTag,
        mimeType = format?.mimeType,
        isAutoGenerated = isAutoGenerated,
    )
}

internal fun StreamInfo.toStreamSet(): StreamSet = StreamSet(
    videoOnly = videoOnlyStreams.orEmpty().mapNotNull { it.toVideoFormat() }.sortedWith(VIDEO_ORDER),
    muxed = videoStreams.orEmpty().mapNotNull { it.toVideoFormat() }.sortedWith(VIDEO_ORDER),
    audio = audioStreams.orEmpty().mapNotNull { it.toAudioFormat() }.sortedWith(AUDIO_ORDER),
    dashManifestUrl = dashMpdUrl.nonBlank(),
    hlsManifestUrl = hlsUrl.nonBlank(),
    subtitles = subtitles.orEmpty().mapNotNull { it.toSubtitleTrack() },
)

internal fun StreamInfo.toVideoDetails(): VideoDetails = VideoDetails(
    id = id,
    title = name,
    description = description?.content().orEmpty(),
    descriptionFormat = description.format(),
    channel = ChannelRef(
        id = YouTubeIds.extractChannelId(uploaderUrl),
        name = uploaderName.orEmpty(),
        avatars = uploaderAvatars.orEmpty().toThumbnails(),
        subscriberCount = uploaderSubscriberCount.known(),
        isVerified = isUploaderVerified,
    ),
    thumbnails = thumbnails.orEmpty().toThumbnails(),
    durationSeconds = duration.positive(),
    viewCount = viewCount.known(),
    likeCount = likeCount.known(),
    uploadDate = uploadDate?.instant,
    uploadedText = textualUploadDate.nonBlank(),
    isLive = streamType.isLive(),
    isShort = isShortFormContent,
    ageLimit = ageLimit.coerceAtLeast(0),
    category = category.nonBlank(),
    tags = tags.orEmpty(),
    chapters = streamSegments.orEmpty().map { Chapter(title = it.title, startSeconds = it.startTimeSeconds) },
    related = relatedItems.orEmpty().filterIsInstance<StreamInfoItem>().mapNotNull { it.toVideoSummary() },
    storyboard = previewFrames.orEmpty().toStoryboard(),
)

/** The sharpest set of preview frames that has a time per frame. */
internal fun List<Frameset>.toStoryboard(): Storyboard? =
    filter { it.durationPerFrame > 0 && it.urls.isNotEmpty() && it.totalCount > 0 }
        .maxByOrNull { it.frameWidth }
        ?.let {
            Storyboard(it.urls, it.frameWidth, it.frameHeight, it.framesPerPageX, it.framesPerPageY, it.totalCount, it.durationPerFrame)
        }

internal fun CommentsInfoItem.toComment(videoUrl: String) = Comment(
    id = commentId,
    author = uploaderName.orEmpty(),
    authorChannelId = YouTubeIds.extractChannelId(uploaderUrl),
    authorAvatars = uploaderAvatars.orEmpty().toThumbnails(),
    text = commentText?.content().orEmpty(),
    textFormat = commentText.format(),
    likeCount = likeCount.toLong().known(),
    publishedText = textualUploadDate.nonBlank(),
    isPinned = isPinned,
    isHearted = isHeartedByUploader,
    isCreator = isChannelOwner,
    isVerified = isUploaderVerified,
    replyCount = replyCount.coerceAtLeast(0),
    replies = replies?.let { PageToken(NewPipeVideoExtractor.CommentContinuation(videoUrl, it)) },
)

internal fun StreamInfoItem.toVideoSummary(): VideoSummary? {
    val id = YouTubeIds.extractVideoId(url) ?: return null
    return VideoSummary(
        id = id,
        title = name,
        channelName = uploaderName.nonBlank(),
        channelId = YouTubeIds.extractChannelId(uploaderUrl),
        thumbnails = thumbnails.orEmpty().toThumbnails(),
        durationSeconds = duration.positive(),
        viewCount = viewCount.known(),
        // RSS feeds give an ISO timestamp here instead of "3 days ago"; the UI formats uploadDate then.
        uploadedText = textualUploadDate.nonBlank()?.takeUnless { ISO_DATE.containsMatchIn(it) },
        // RSS feeds don't set the flag, but link Shorts as /shorts/<id>.
        isShort = isShortFormContent || "/shorts/" in url,
        isLive = streamType.isLive(),
        isChannelVerified = isUploaderVerified,
        channelAvatars = uploaderAvatars.orEmpty().toThumbnails(),
        uploadDate = uploadDate?.instant,
    )
}

internal fun ChannelInfoItem.toChannelSummary(): ChannelSummary? {
    val id = YouTubeIds.extractChannelId(url) ?: return null
    return ChannelSummary(
        id = id,
        name = name,
        thumbnails = thumbnails.orEmpty().toThumbnails(),
        subscriberCount = subscriberCount.known(),
        videoCount = streamCount.known(),
        description = description.nonBlank(),
        isVerified = isVerified,
    )
}

internal fun PlaylistInfoItem.toPlaylistSummary(): PlaylistSummary? {
    val id = YouTubeIds.extractPlaylistId(url) ?: return null
    return PlaylistSummary(
        id = id,
        title = name,
        uploaderName = uploaderName.nonBlank(),
        thumbnails = thumbnails.orEmpty().toThumbnails(),
        videoCount = streamCount.known(),
    )
}

internal fun InfoItem.toSearchItem(): SearchItem? = when (this) {
    is StreamInfoItem -> toVideoSummary()?.let(SearchItem::Video)
    is ChannelInfoItem -> toChannelSummary()?.let(SearchItem::Channel)
    is PlaylistInfoItem -> toPlaylistSummary()?.let(SearchItem::Playlist)
    else -> null
}
