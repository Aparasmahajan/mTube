package com.utube.core.download

import com.utube.core.extractor.model.AudioFormat
import com.utube.core.extractor.model.AudioTrackKind
import com.utube.core.extractor.model.StreamSet
import com.utube.core.extractor.model.VideoFormat

/** Output container for a download. */
internal enum class Container(val extension: String, val label: String) {
    MP4("mp4", "MP4"),
    WEBM("webm", "WebM"),
    M4A("m4a", "M4A"),
    WEBM_AUDIO("webm", "WebM"),
}

/** The streams to fetch for one [DownloadOption]: [video] is null for audio only. */
internal data class DownloadPlan(val video: VideoFormat?, val audio: AudioFormat, val container: Container) {
    val sizeBytes: Long?
        get() {
            val audioSize = audio.contentLength ?: return null
            return if (video == null) audioSize else video.contentLength?.plus(audioSize)
        }
}

/**
 * What can be downloaded and muxed on the device with MediaMuxer: H.264 + AAC into MP4, or
 * VP9 + Opus into WebM (YouTube serves above 1080p only as VP9/AV1). AV1 and HDR are skipped:
 * MediaMuxer can't write AV1 before Android 14 and HDR would play washed out on most screens.
 */
internal object FormatSelection {

    fun options(streams: StreamSet): List<DownloadOption> {
        val heights = streams.videoOnly.filter(::isUsable).mapNotNull { it.qualityHeight() }
            .distinct()
            .sortedDescending()
        val video = heights.mapNotNull { height ->
            plan(streams, height)?.let { DownloadOption(height, "${height}p", it.container.label, it.sizeBytes) }
        }
        val audio = plan(streams, null)?.let { DownloadOption(null, AUDIO_LABEL, it.container.label, it.sizeBytes) }
        return video + listOfNotNull(audio)
    }

    /** Streams for [height] (null = audio only), or null when that option isn't available. */
    fun plan(streams: StreamSet, height: Int?): DownloadPlan? {
        val aac = bestAudio(streams) { it.isAac() }
        val opus = bestAudio(streams) { it.isOpus() }
        if (height == null) {
            return aac?.let { DownloadPlan(null, it, Container.M4A) }
                ?: opus?.let { DownloadPlan(null, it, Container.WEBM_AUDIO) }
        }
        val candidates = streams.videoOnly.filter { isUsable(it) && it.qualityHeight() == height }
        val avc = candidates.filter { it.isAvc() }.maxWithOrNull(byFpsThenBitrate)
        if (avc != null && aac != null) return DownloadPlan(avc, aac, Container.MP4)
        val vp9 = candidates.filter { it.isVp9() }.maxWithOrNull(byFpsThenBitrate)
        if (vp9 != null && opus != null) return DownloadPlan(vp9, opus, Container.WEBM)
        return null
    }

    private fun isUsable(format: VideoFormat): Boolean =
        !format.isHdr && format.url.isNotEmpty() && (format.isAvc() || format.isVp9())

    private fun bestAudio(streams: StreamSet, accept: (AudioFormat) -> Boolean): AudioFormat? =
        streams.audio
            .filter { accept(it) && it.url.isNotEmpty() && it.trackKind.let { kind -> kind == null || kind == AudioTrackKind.ORIGINAL } }
            .maxByOrNull { it.bitrate ?: it.averageBitrateKbps?.times(1000) ?: 0 }

    private val byFpsThenBitrate = compareBy<VideoFormat>({ it.fps ?: 0 }, { it.bitrate ?: 0 })

    const val AUDIO_LABEL = "Audio"
}

/** Quality as YouTube labels it: the short side, so a vertical 1080×1920 video is "1080p". */
internal fun VideoFormat.qualityHeight(): Int? {
    val w = width ?: 0
    val h = height ?: 0
    return when {
        w > 0 && h > 0 -> minOf(w, h)
        h > 0 -> h
        else -> null
    }
}

private fun VideoFormat.isAvc() = codec.orEmpty().startsWith("avc1")
private fun VideoFormat.isVp9() = codec.orEmpty().let { it.startsWith("vp9") || it.startsWith("vp09") }
private fun AudioFormat.isAac() = codec.orEmpty().startsWith("mp4a")
private fun AudioFormat.isOpus() = codec.orEmpty().startsWith("opus")
