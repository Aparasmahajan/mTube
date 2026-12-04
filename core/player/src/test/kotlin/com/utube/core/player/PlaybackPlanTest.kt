package com.utube.core.player

import com.utube.core.data.model.AudioQuality
import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.model.AudioTrackKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackPlanTest {

    private val youtubeLadder = listOf(
        videoFormat("vp9", 2160, 60), videoFormat("av1", 2160, 60),
        videoFormat("vp9", 1080, 60), videoFormat("avc", 1080, 60), videoFormat("av1", 1080, 60),
        videoFormat("vp9", 720), videoFormat("avc", 720), videoFormat("av1", 720),
    )
    private val audio = listOf(audioFormat("audio/webm", 140_000), audioFormat("audio/mp4", 130_000))

    private fun hardware(vararg codecs: VideoCodec) = CodecSupport { it in codecs }

    @Test
    fun codec_isTheHardwareOneReachingTheHighestResolution() {
        val chosen = selectDashVideo(youtubeLadder, hardware(VideoCodec.VP9))

        assertEquals(setOf("vp9"), chosen.map { it.codec }.toSet())
        assertEquals(listOf(2160, 1080, 720), chosen.map { it.height })
    }

    @Test
    fun codec_tieOnResolutionPrefersAv1ThenVp9() {
        assertEquals(setOf(VideoCodec.AV1), selectDashVideo(youtubeLadder, hardware(VideoCodec.AV1, VideoCodec.VP9)).codecs())
    }

    @Test
    fun codec_withoutHardwareVp9OrAv1_fallsBackToAvc() {
        val chosen = selectDashVideo(youtubeLadder, hardware())

        assertEquals(setOf(VideoCodec.AVC), chosen.codecs())
        assertEquals(1080, chosen.maxOf { it.height!! })
    }

    @Test
    fun codec_withNoAvcAndNoHardware_stillPicksSomething() {
        val vp9Only = youtubeLadder.filter { it.codec == "vp9" }
        assertEquals(setOf(VideoCodec.VP9), selectDashVideo(vp9Only, hardware()).codecs())
    }

    @Test
    fun dashVideo_skipsHdrAndFormatsWithoutRanges() {
        val formats = listOf(videoFormat("vp9", 2160, hdr = true), videoFormat("vp9", 1440, ranges = false), videoFormat("vp9", 1080))
        assertEquals(listOf(1080), selectDashVideo(formats, hardware(VideoCodec.VP9)).map { it.height })
    }

    @Test
    fun dashAudio_prefersOriginalTrackAndOpus() {
        val formats = listOf(
            audioFormat("audio/mp4", 130_000, trackId = "de.3", kind = AudioTrackKind.DUBBED),
            audioFormat("audio/webm", 140_000, trackId = "de.3", kind = AudioTrackKind.DUBBED),
            audioFormat("audio/mp4", 130_000, trackId = "en.4", kind = AudioTrackKind.ORIGINAL),
            audioFormat("audio/webm", 140_000, trackId = "en.4", kind = AudioTrackKind.ORIGINAL),
            audioFormat("audio/webm", 60_000, trackId = "en.4", kind = AudioTrackKind.ORIGINAL),
        )
        val chosen = selectDashAudio(formats)

        assertEquals(setOf("en.4"), chosen.map { it.trackId }.toSet())
        assertEquals(setOf("audio/webm"), chosen.map { it.mimeType }.toSet())
        assertEquals(2, chosen.size)
    }

    @Test
    fun dashAudio_usesAacWhenThereIsNoOpus() {
        val chosen = selectDashAudio(listOf(audioFormat("audio/mp4", 130_000), audioFormat("audio/mp4", 50_000)))
        assertEquals(listOf(130_000, 50_000), chosen.map { it.bitrate })
    }

    @Test
    fun plan_adaptiveFormatsWithRanges_buildLocalDash() {
        val plan = planPlayback(resolved(videoOnly = youtubeLadder, audio = audio), hardware(VideoCodec.VP9))

        assertTrue(plan is PlaybackPlan.LocalDash)
        plan as PlaybackPlan.LocalDash
        assertTrue(plan.manifest.contains("mediaPresentationDuration=\"PT634.601S\""))
    }

    @Test
    fun plan_live_prefersHls() {
        val plan = planPlayback(
            resolved(videoOnly = youtubeLadder, audio = audio, hls = "https://manifest/x.m3u8", isLive = true),
            hardware(),
        )
        assertEquals(PlaybackPlan.Hls("https://manifest/x.m3u8"), plan)
    }

    @Test
    fun plan_withoutRanges_mergesBestAvcUpTo1080() {
        val noRanges = listOf(videoFormat("vp9", 2160, ranges = false), videoFormat("avc", 1080, ranges = false), videoFormat("avc", 720, ranges = false))
        val plan = planPlayback(resolved(videoOnly = noRanges, audio = listOf(audioFormat("audio/mp4", 1, ranges = false))), hardware())

        plan as PlaybackPlan.Merged
        assertEquals(noRanges[1].url, plan.videoUrl)
    }

    @Test
    fun plan_muxedOnly_isProgressive() {
        val muxed = videoFormat("avc", 360, ranges = false).copy(isVideoOnly = false)
        assertEquals(PlaybackPlan.Progressive(muxed.url), planPlayback(resolved(muxed = listOf(muxed)), hardware()))
    }

    @Test
    fun audioOnly_buildsAnAudioDashManifestWithoutVideo() {
        val plan = planAudioOnly(resolved(videoOnly = youtubeLadder, audio = audio), hardware(VideoCodec.VP9))

        plan as PlaybackPlan.LocalDash
        assertTrue(plan.video.isEmpty())
        assertTrue(plan.manifest.contains("contentType=\"audio\""))
        assertTrue(!plan.manifest.contains("contentType=\"video\""))
    }

    @Test
    fun audioQuality_picksOneFormat_maxNormalOrLow() {
        val formats = listOf(
            audioFormat("audio/webm", 160_000),
            audioFormat("audio/mp4", 128_000),
            audioFormat("audio/webm", 70_000),
            audioFormat("audio/webm", 50_000),
            audioFormat("audio/mp4", 48_000),
        )

        assertEquals(160_000, selectAudioForQuality(formats, AudioQuality.MAX)?.bitrate)
        assertEquals(128_000, selectAudioForQuality(formats, AudioQuality.NORMAL)?.bitrate)
        assertEquals("audio/mp4", selectAudioForQuality(formats, AudioQuality.LOW)?.mimeType)

        val plan = planAudioOnly(resolved(audio = formats), hardware(), AudioQuality.LOW) as PlaybackPlan.LocalDash
        assertEquals(listOf(48_000), plan.audio.map { it.bitrate })
    }

    @Test
    fun audioOnly_withoutRanges_playsTheAudioFile() {
        val file = audioFormat("audio/mp4", 1, ranges = false)
        assertEquals(PlaybackPlan.AudioOnly(file.url), planAudioOnly(resolved(videoOnly = youtubeLadder, audio = listOf(file)), hardware()))
    }

    @Test(expected = ExtractorException.NoPlayableStreams::class)
    fun plan_nothingPlayable_throws() {
        planPlayback(resolved(), hardware())
    }

    private fun List<com.utube.core.extractor.model.VideoFormat>.codecs() = map { VideoCodec.of(it.codec) }.toSet()
}
