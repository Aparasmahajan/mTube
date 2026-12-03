package com.utube.core.player.dash

import com.utube.core.extractor.model.AudioFormat
import com.utube.core.extractor.model.VideoFormat
import java.util.Locale

/**
 * Builds a static, on-demand DASH manifest (ISO/IEC 23009-1, `isoff-on-demand` profile) from
 * YouTube's adaptive formats.
 *
 * Each adaptive format is a single file with a segment index (MP4 `sidx` or WebM Cues), so a
 * `SegmentBase` with the init and index byte ranges is all a player needs to seek and to switch
 * quality between segments. This is what YouTube's own web player does with the same formats.
 */
internal object DashManifestBuilder {

    fun build(video: List<VideoFormat>, audio: List<AudioFormat>, durationMs: Long): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
        append("""<MPD xmlns="urn:mpeg:dash:schema:mpd:2011" profiles="urn:mpeg:dash:profile:isoff-on-demand:2011"""")
        append(""" type="static" minBufferTime="PT1.500S" mediaPresentationDuration="${isoDuration(durationMs)}">""")
        append('\n').append("<Period>\n")

        if (video.isNotEmpty()) {
            append("""<AdaptationSet id="0" contentType="video" mimeType="${video.first().mimeType.attr()}"""")
            append(""" subsegmentAlignment="true" subsegmentStartsWithSAP="1">""").append('\n')
            video.forEachIndexed { index, format ->
                append("""<Representation id="v${format.itag ?: index}" codecs="${format.codec.attr()}"""")
                append(""" bandwidth="${format.bitrate ?: 0}"""")
                format.width?.let { append(""" width="$it"""") }
                format.height?.let { append(""" height="$it"""") }
                format.fps?.let { append(""" frameRate="$it"""") }
                append(">\n")
                appendSegment(format.url, format.initRange.toString(), format.indexRange.toString())
                append("</Representation>\n")
            }
            append("</AdaptationSet>\n")
        }

        if (audio.isNotEmpty()) {
            val language = audio.first().language
            append("""<AdaptationSet id="1" contentType="audio" mimeType="${audio.first().mimeType.attr()}"""")
            language?.let { append(""" lang="${it.attr()}"""") }
            append(""" subsegmentAlignment="true" subsegmentStartsWithSAP="1">""").append('\n')
            audio.forEachIndexed { index, format ->
                append("""<Representation id="a${format.itag ?: index}" codecs="${format.codec.attr()}"""")
                append(""" bandwidth="${format.bitrate ?: ((format.averageBitrateKbps ?: 0) * 1000)}"""")
                format.sampleRate?.let { append(""" audioSamplingRate="$it"""") }
                append(">\n")
                format.channels?.let {
                    append("""<AudioChannelConfiguration schemeIdUri="urn:mpeg:dash:23003:3:audio_channel_configuration:2011" value="$it"/>""")
                    append('\n')
                }
                appendSegment(format.url, format.initRange.toString(), format.indexRange.toString())
                append("</Representation>\n")
            }
            append("</AdaptationSet>\n")
        }

        append("</Period>\n</MPD>\n")
    }

    private fun StringBuilder.appendSegment(url: String, initRange: String, indexRange: String) {
        append("<BaseURL>").append(url.attr()).append("</BaseURL>\n")
        append("""<SegmentBase indexRange="$indexRange"><Initialization range="$initRange"/></SegmentBase>""")
        append('\n')
    }

    /** 634566 → "PT634.566S". */
    internal fun isoDuration(ms: Long): String = String.format(Locale.ROOT, "PT%d.%03dS", ms / 1000, ms % 1000)

    private fun String?.attr(): String = orEmpty()
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
