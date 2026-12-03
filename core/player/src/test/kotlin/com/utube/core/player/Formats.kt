package com.utube.core.player

import com.utube.core.extractor.model.AudioFormat
import com.utube.core.extractor.model.AudioTrackKind
import com.utube.core.extractor.model.ByteRange
import com.utube.core.extractor.model.ChannelRef
import com.utube.core.extractor.model.Delivery
import com.utube.core.extractor.model.ResolvedVideo
import com.utube.core.extractor.model.StreamSet
import com.utube.core.extractor.model.TextFormat
import com.utube.core.extractor.model.VideoDetails
import com.utube.core.extractor.model.VideoFormat

private val CODECS = mapOf("avc" to ("video/mp4" to "avc1.4D401F"), "vp9" to ("video/webm" to "vp9"), "av1" to ("video/mp4" to "av01.0.08M.08"))

fun videoFormat(
    codec: String,
    height: Int,
    fps: Int = 30,
    hdr: Boolean = false,
    ranges: Boolean = true,
    itag: Int = height + codec.hashCode() % 100,
): VideoFormat {
    val (mime, codecs) = CODECS.getValue(codec)
    return VideoFormat(
        url = "https://rr1.googlevideo.com/videoplayback?itag=$itag&c=VISIONOS&n=abc",
        itag = itag, mimeType = mime, codec = codecs, label = "${height}p", width = height * 16 / 9,
        height = height, fps = fps, bitrate = height * 1000, contentLength = null, isHdr = hdr,
        isVideoOnly = true, delivery = Delivery.PROGRESSIVE,
        initRange = if (ranges) ByteRange(0, 740) else null,
        indexRange = if (ranges) ByteRange(741, 2248) else null,
        durationMs = 634_566,
    )
}

fun audioFormat(
    mime: String,
    bitrate: Int,
    trackId: String? = null,
    kind: AudioTrackKind? = null,
    ranges: Boolean = true,
): AudioFormat = AudioFormat(
    url = "https://rr1.googlevideo.com/videoplayback?mime=$mime&br=$bitrate&track=$trackId",
    itag = bitrate, mimeType = mime, codec = if (mime == "audio/webm") "opus" else "mp4a.40.2",
    bitrate = bitrate, averageBitrateKbps = bitrate / 1000, contentLength = null, trackId = trackId,
    trackName = null, language = "en", trackKind = kind, delivery = Delivery.PROGRESSIVE,
    sampleRate = 48_000, channels = 2,
    initRange = if (ranges) ByteRange(0, 258) else null,
    indexRange = if (ranges) ByteRange(259, 1343) else null,
    durationMs = 634_601,
)

fun resolved(
    videoOnly: List<VideoFormat> = emptyList(),
    audio: List<AudioFormat> = emptyList(),
    muxed: List<VideoFormat> = emptyList(),
    hls: String? = null,
    isLive: Boolean = false,
) = ResolvedVideo(
    details = VideoDetails(
        id = "aqz-KE-bpKQ", title = "t", description = "", descriptionFormat = TextFormat.PLAIN,
        channel = ChannelRef(null, "c", emptyList(), null, false), thumbnails = emptyList(),
        durationSeconds = 635, viewCount = null, likeCount = null, uploadDate = null, uploadedText = null,
        isLive = isLive, isShort = false, ageLimit = 0, category = null, tags = emptyList(),
        chapters = emptyList(), related = emptyList(),
    ),
    streams = StreamSet(videoOnly, muxed, audio, dashManifestUrl = null, hlsManifestUrl = hls, subtitles = emptyList()),
    source = "test",
)
