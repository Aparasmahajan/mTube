package com.utube.core.extractor.newpipe

import java.util.Locale
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.VideoStream

internal fun videoStream(resolution: String, videoOnly: Boolean, format: MediaFormat = MediaFormat.MPEG_4): VideoStream =
    VideoStream.Builder()
        .setId("v-$resolution-$videoOnly")
        .setContent("https://rr1.googlevideo.com/videoplayback?res=$resolution&vo=$videoOnly", true)
        .setMediaFormat(format)
        .setDeliveryMethod(DeliveryMethod.PROGRESSIVE_HTTP)
        .setIsVideoOnly(videoOnly)
        .setResolution(resolution)
        .build()

internal fun audioStream(
    kbps: Int,
    type: AudioTrackType? = AudioTrackType.ORIGINAL,
    locale: Locale? = Locale.US,
): AudioStream = AudioStream.Builder()
    .setId("a-$kbps")
    .setContent("https://rr1.googlevideo.com/videoplayback?abr=$kbps", true)
    .setMediaFormat(MediaFormat.M4A)
    .setDeliveryMethod(DeliveryMethod.PROGRESSIVE_HTTP)
    .setAverageBitrate(kbps)
    .setAudioTrackType(type)
    .setAudioLocale(locale)
    .build()

internal fun streamInfo(
    id: String = "dQw4w9WgXcQ",
    type: StreamType = StreamType.VIDEO_STREAM,
    configure: StreamInfo.() -> Unit = {},
): StreamInfo = StreamInfo(0, "https://www.youtube.com/watch?v=$id", "https://www.youtube.com/watch?v=$id", type, id, "Title $id", 0)
    .apply(configure)
