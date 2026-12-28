package com.utube.core.download

import com.utube.core.data.model.AudioQuality
import com.utube.core.extractor.model.AudioFormat
import com.utube.core.extractor.model.AudioTrackKind
import com.utube.core.extractor.model.Delivery
import com.utube.core.extractor.model.StreamSet
import com.utube.core.extractor.model.VideoFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FormatSelectionTest {

    private fun video(itag: Int, codec: String, height: Int, fps: Int = 30, hdr: Boolean = false, size: Long? = 1_000) = VideoFormat(
        url = "https://v/$itag", itag = itag, mimeType = null, codec = codec, label = "${height}p", width = height * 16 / 9,
        height = height, fps = fps, bitrate = height * 1000, contentLength = size, isHdr = hdr, isVideoOnly = true,
        delivery = Delivery.PROGRESSIVE,
    )

    private fun audio(itag: Int, codec: String, bitrate: Int, kind: AudioTrackKind? = AudioTrackKind.ORIGINAL) = AudioFormat(
        url = "https://a/$itag", itag = itag, mimeType = null, codec = codec, bitrate = bitrate, averageBitrateKbps = null,
        contentLength = 100, trackId = null, trackName = null, language = null, trackKind = kind, delivery = Delivery.PROGRESSIVE,
    )

    private val streams = StreamSet(
        videoOnly = listOf(
            video(401, "av01.0.12M.08", 2160),
            video(313, "vp9", 2160),
            video(337, "vp09.02.51.10", 2160, hdr = true),
            video(299, "avc1.64002a", 1080, fps = 60),
            video(137, "avc1.640028", 1080),
            video(248, "vp9", 1080),
            video(136, "avc1.4d401f", 720, size = null),
        ),
        muxed = emptyList(),
        audio = listOf(
            audio(140, "mp4a.40.2", 128_000),
            audio(251, "opus", 160_000),
            audio(600, "opus", 300_000, kind = AudioTrackKind.DUBBED),
        ),
        dashManifestUrl = null,
        hlsManifestUrl = null,
        subtitles = emptyList(),
    )

    @Test
    fun options_listMuxableHeightsAndAudio() {
        val options = FormatSelection.options(streams)

        assertEquals(listOf(2160, 1080, 720, null), options.map { it.height })
        assertEquals(listOf("WebM", "MP4", "MP4", "M4A"), options.map { it.container })
        assertEquals(1_100L, options[1].sizeBytes)
        assertNull("unknown video size means unknown total", options[2].sizeBytes)
    }

    @Test
    fun plan_prefersAvcAndAacThenHigherFps() {
        val plan = FormatSelection.plan(streams, 1080)!!
        assertEquals(299, plan.video?.itag)
        assertEquals(140, plan.audio.itag)
        assertEquals(Container.MP4, plan.container)
    }

    @Test
    fun plan_usesVp9AndOriginalOpusAbove1080p() {
        val plan = FormatSelection.plan(streams, 2160)!!
        assertEquals(313, plan.video?.itag)
        assertEquals(251, plan.audio.itag)
        assertEquals(Container.WEBM, plan.container)
    }

    @Test
    fun audioOnly_isAacInM4a() {
        val plan = FormatSelection.plan(streams, null)!!
        assertNull(plan.video)
        assertEquals(140, plan.audio.itag)
        assertEquals(Container.M4A, plan.container)
    }

    @Test
    fun songs_followTheDownloadQuality() {
        val all = streams.copy(audio = streams.audio + audio(249, "opus", 50_000))

        val best = FormatSelection.songPlan(all, AudioQuality.MAX)!!
        assertEquals("never a dubbed track", 251, best.audio.itag)
        assertEquals(Container.WEBM_AUDIO, best.container)
        assertEquals(140, FormatSelection.songPlan(all, AudioQuality.NORMAL)!!.audio.itag)
        assertEquals(249, FormatSelection.songPlan(all, AudioQuality.LOW)!!.audio.itag)
        assertNull(FormatSelection.songPlan(all.copy(audio = emptyList()), AudioQuality.MAX))
    }

    @Test
    fun missingHeight_hasNoPlan() {
        assertNull(FormatSelection.plan(streams, 480))
    }
}
