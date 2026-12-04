package com.utube.core.player

import com.utube.core.data.model.AudioQuality
import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.model.AudioFormat
import com.utube.core.extractor.model.AudioTrackKind
import com.utube.core.extractor.model.Delivery
import com.utube.core.extractor.model.ResolvedVideo
import com.utube.core.extractor.model.VideoFormat
import com.utube.core.player.dash.DashManifestBuilder
import kotlin.math.abs

/** How a video will be played. Decided without touching Android, so it can be unit tested. */
internal sealed interface PlaybackPlan {
    /** A DASH manifest built locally from adaptive formats: adaptive bitrate, all qualities. */
    data class LocalDash(val manifest: String, val video: List<VideoFormat>, val audio: List<AudioFormat>) : PlaybackPlan

    data class Hls(val url: String) : PlaybackPlan

    data class RemoteDash(val url: String) : PlaybackPlan

    /** A single file with audio and video. */
    data class Progressive(val url: String) : PlaybackPlan

    /** One video-only file merged with one audio file, without adaptive switching. */
    data class Merged(val videoUrl: String, val audioUrl: String) : PlaybackPlan

    data class AudioOnly(val url: String) : PlaybackPlan
}

/** Preference between codecs that reach the same height: better compression first. */
private val CODEC_PREFERENCE = listOf(VideoCodec.AV1, VideoCodec.VP9, VideoCodec.AVC)

private const val FALLBACK_MAX_HEIGHT = 1080

internal fun planPlayback(video: ResolvedVideo, codecs: CodecSupport): PlaybackPlan {
    val streams = video.streams
    if (video.details.isLive) {
        streams.hlsManifestUrl?.let { return PlaybackPlan.Hls(it) }
        streams.dashManifestUrl?.let { return PlaybackPlan.RemoteDash(it) }
    }

    val dashVideo = selectDashVideo(streams.videoOnly, codecs)
    val dashAudio = selectDashAudio(streams.audio)
    val durationMs = (dashVideo.mapNotNull { it.durationMs } + dashAudio.mapNotNull { it.durationMs }).maxOrNull()
        ?: video.details.durationSeconds?.times(1000)
    if (dashVideo.isNotEmpty() && dashAudio.isNotEmpty() && durationMs != null) {
        return PlaybackPlan.LocalDash(DashManifestBuilder.build(dashVideo, dashAudio, durationMs), dashVideo, dashAudio)
    }

    streams.hlsManifestUrl?.let { return PlaybackPlan.Hls(it) }
    streams.dashManifestUrl?.let { return PlaybackPlan.RemoteDash(it) }
    streams.muxed.firstOrNull { it.delivery == Delivery.PROGRESSIVE }?.let { return PlaybackPlan.Progressive(it.url) }

    val audio = streams.audio.firstOrNull { it.delivery == Delivery.PROGRESSIVE }
        ?: throw ExtractorException.NoPlayableStreams(video.details.id)
    // Without index ranges there's no adaptive switching, so pick one safe format: the best AVC
    // up to 1080p (decodable everywhere), else the smallest of whatever there is.
    val progressiveVideo = streams.videoOnly.filter { it.delivery == Delivery.PROGRESSIVE && !it.isHdr }
    val fallbackVideo = progressiveVideo.firstOrNull {
        VideoCodec.of(it.codec) == VideoCodec.AVC && (it.height ?: 0) <= FALLBACK_MAX_HEIGHT
    } ?: progressiveVideo.lastOrNull()
    return if (fallbackVideo != null) PlaybackPlan.Merged(fallbackVideo.url, audio.url) else PlaybackPlan.AudioOnly(audio.url)
}

/**
 * How to play only the sound of [video] (the music app): a local DASH manifest over the audio
 * formats, as for video, else a single audio file, else whatever the full plan would play.
 * With a [quality], the manifest holds just the one format for it; without, the player adapts.
 */
internal fun planAudioOnly(video: ResolvedVideo, codecs: CodecSupport, quality: AudioQuality? = null): PlaybackPlan {
    val streams = video.streams
    if (!video.details.isLive) {
        val dashAudio = if (quality != null) {
            listOfNotNull(selectAudioForQuality(streams.audio, quality))
        } else {
            selectDashAudio(streams.audio)
        }
        val durationMs = dashAudio.mapNotNull { it.durationMs }.maxOrNull() ?: video.details.durationSeconds?.times(1000)
        if (dashAudio.isNotEmpty() && durationMs != null) {
            return PlaybackPlan.LocalDash(DashManifestBuilder.build(emptyList(), dashAudio, durationMs), emptyList(), dashAudio)
        }
        streams.audio.firstOrNull { it.delivery == Delivery.PROGRESSIVE }?.let { return PlaybackPlan.AudioOnly(it.url) }
    }
    return planPlayback(video, codecs)
}

/**
 * Picks the video formats for one DASH adaptation set: a single codec, so the player can switch
 * between qualities seamlessly.
 *
 * The codec is the one that reaches the highest resolution among those the device decodes in
 * hardware (AVC always counts, since every device can decode it). Ties go to the codec with the
 * better compression. HDR formats are left out until the player can check the display for HDR.
 */
internal fun selectDashVideo(formats: List<VideoFormat>, codecs: CodecSupport): List<VideoFormat> {
    val byCodec = formats
        .filter { it.isDashReady() && !it.isHdr }
        .groupBy { VideoCodec.of(it.codec) }
        .filterKeys { it != null }
        .mapKeys { it.key!! }
    if (byCodec.isEmpty()) return emptyList()

    val candidates = byCodec.keys
        .filter { it == VideoCodec.AVC || codecs.hasHardwareDecoder(it) }
        .ifEmpty { byCodec.keys.toList() }
    val codec = candidates.maxWith(
        compareBy<VideoCodec> { codec -> byCodec.getValue(codec).maxOf { it.height ?: 0 } }
            .thenByDescending { CODEC_PREFERENCE.indexOf(it) },
    )
    val chosen = byCodec.getValue(codec)
    // An adaptation set has one container type.
    val mimeType = chosen.groupingBy { it.mimeType }.eachCount().maxBy { it.value }.key
    return chosen.filter { it.mimeType == mimeType }
}

/**
 * Picks the audio formats for one DASH adaptation set: one language track (the original when
 * the video has dubs) and one container, Opus/WebM when available since it sounds better per
 * bit than AAC.
 */
internal fun selectDashAudio(formats: List<AudioFormat>): List<AudioFormat> {
    val usable = formats.filter { it.isDashReady() && it.mimeType in AUDIO_MIME_TYPES }
    if (usable.isEmpty()) return emptyList()

    val trackId = (usable.firstOrNull { it.trackKind == AudioTrackKind.ORIGINAL } ?: usable.first()).trackId
    val track = usable.filter { it.trackId == trackId }
    return track.filter { it.mimeType == "audio/webm" }.ifEmpty { track.filter { it.mimeType == "audio/mp4" } }
}

/**
 * The one audio format of the original track for [quality]: the highest bitrate, the one closest
 * to 128 kbps, or the smallest. Opus wins ties, since it sounds better per bit than AAC.
 */
internal fun selectAudioForQuality(formats: List<AudioFormat>, quality: AudioQuality): AudioFormat? {
    val usable = formats.filter { it.isDashReady() && it.mimeType in AUDIO_MIME_TYPES }
    if (usable.isEmpty()) return null
    val trackId = (usable.firstOrNull { it.trackKind == AudioTrackKind.ORIGINAL } ?: usable.first()).trackId
    val track = usable.filter { it.trackId == trackId }
    val opusFirst = compareBy<AudioFormat> { if (it.mimeType == "audio/webm") 0 else 1 }
    return when (quality) {
        AudioQuality.MAX -> track.minWith(compareByDescending<AudioFormat> { it.bitsPerSecond() }.then(opusFirst))
        AudioQuality.NORMAL -> track.minWith(compareBy<AudioFormat> { abs(it.bitsPerSecond() - NORMAL_BPS) }.then(opusFirst))
        AudioQuality.LOW -> track.minWith(compareBy<AudioFormat> { it.bitsPerSecond() }.then(opusFirst))
    }
}

private fun AudioFormat.bitsPerSecond(): Int = bitrate ?: averageBitrateKbps?.times(1000) ?: 0

private const val NORMAL_BPS = 128_000

private val AUDIO_MIME_TYPES = setOf("audio/webm", "audio/mp4")

private fun VideoFormat.isDashReady() =
    delivery == Delivery.PROGRESSIVE && mimeType != null && codec != null && height != null &&
        initRange != null && indexRange != null

private fun AudioFormat.isDashReady() =
    delivery == Delivery.PROGRESSIVE && mimeType != null && codec != null && initRange != null && indexRange != null
