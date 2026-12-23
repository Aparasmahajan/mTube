package com.utube.core.extractor.newpipe

import com.utube.core.extractor.model.AudioTrackKind
import com.utube.core.extractor.model.ByteRange
import com.utube.core.extractor.model.Delivery
import com.utube.core.extractor.model.TextFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.services.youtube.ItagItem
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.Description
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamSegment
import org.schabi.newpipe.extractor.stream.StreamType

class NewPipeMappersTest {

    @Test
    fun itagMetadata_mapsByteRangesDurationAndAudioDetails() {
        val itag = ItagItem(ItagItem.getItag(140)).apply {
            initStart = 0; initEnd = 722; indexStart = 723; indexEnd = 1522
            approxDurationMs = 634_624; sampleRate = 44_100; audioChannels = 2
        }
        val noRanges = ItagItem(ItagItem.getItag(251)) // NewPipe leaves ranges at -1 when YouTube omits them
        fun stream(id: String, item: ItagItem) = AudioStream.Builder()
            .setId(id)
            .setContent("https://rr1.googlevideo.com/videoplayback?itag=${item.id}", true)
            .setMediaFormat(MediaFormat.M4A)
            .setDeliveryMethod(DeliveryMethod.PROGRESSIVE_HTTP)
            .setAverageBitrate(128)
            .setItagItem(item)
            .build()

        val formats = streamInfo { audioStreams = listOf(stream("a", itag), stream("b", noRanges)) }.toStreamSet().audio
        val withRanges = formats.single { it.itag == 140 }
        val without = formats.single { it.itag == 251 }

        assertEquals(ByteRange(0, 722), withRanges.initRange)
        assertEquals(ByteRange(723, 1522), withRanges.indexRange)
        assertEquals(634_624L, withRanges.durationMs)
        assertEquals(44_100, withRanges.sampleRate)
        assertEquals(2, withRanges.channels)
        assertNull(without.initRange)
        assertNull(without.indexRange)
    }

    @Test
    fun videoFormats_parseResolutionLabelsAndSortBestFirst() {
        val info = streamInfo {
            videoOnlyStreams = listOf(
                videoStream("720p", videoOnly = true),
                videoStream("1080p60 HDR", videoOnly = true),
                videoStream("1080p", videoOnly = true),
                videoStream("2160p60", videoOnly = true),
            )
        }

        val formats = info.toStreamSet().videoOnly

        assertEquals(listOf("2160p60", "1080p60 HDR", "1080p", "720p"), formats.map { it.label })
        assertEquals(listOf(2160, 1080, 1080, 720), formats.map { it.height })
        assertEquals(listOf(60, 60, null, null), formats.map { it.fps })
        assertEquals(listOf(false, true, false, false), formats.map { it.isHdr })
        assertTrue(formats.all { it.isVideoOnly && it.delivery == Delivery.PROGRESSIVE })
        assertEquals("video/mp4", formats.first().mimeType)
    }

    @Test
    fun streamSet_separatesMuxedAndAudioAndReportsMaxHeight() {
        val info = streamInfo {
            videoStreams = listOf(videoStream("360p", videoOnly = false))
            videoOnlyStreams = listOf(videoStream("1440p", videoOnly = true))
            audioStreams = listOf(audioStream(48), audioStream(160), audioStream(128, AudioTrackType.DUBBED, null))
            hlsUrl = ""
            dashMpdUrl = "https://manifest.googlevideo.com/api/manifest/dash/x"
        }

        val streams = info.toStreamSet()

        assertEquals(1, streams.muxed.size)
        assertFalse(streams.muxed.single().isVideoOnly)
        assertEquals(1440, streams.maxHeight)
        assertEquals(listOf(160, 128, 48), streams.audio.map { it.averageBitrateKbps })
        assertEquals(AudioTrackKind.ORIGINAL, streams.audio.first().trackKind)
        assertEquals("en-US", streams.audio.first().language)
        assertEquals(AudioTrackKind.DUBBED, streams.audio[1].trackKind)
        assertNull(streams.audio[1].language)
        assertNull("blank HLS URL becomes null", streams.hlsManifestUrl)
        assertTrue(streams.isPlayable)
    }

    @Test
    fun emptyStreamInfo_isNotPlayable() {
        assertFalse(streamInfo().toStreamSet().isPlayable)
    }

    @Test
    fun videoDetails_mapMetadataAndNormaliseUnknowns() {
        val info = streamInfo(type = StreamType.LIVE_STREAM) {
            uploaderName = "Google for Developers"
            uploaderUrl = "https://www.youtube.com/channel/UC_x5XG1OV2P6uZZ5FSM9Ttw"
            viewCount = 1234
            likeCount = -1
            duration = 0
            description = Description("<b>hi</b>", Description.Type.HTML)
            thumbnails = listOf(Image("https://i.ytimg.com/vi/x/hq.jpg", 360, 480, Image.ResolutionLevel.MEDIUM))
            streamSegments = listOf(StreamSegment("Intro", 0), StreamSegment("Main", 95))
        }

        val details = info.toVideoDetails()

        assertEquals("dQw4w9WgXcQ", details.id)
        assertEquals("UC_x5XG1OV2P6uZZ5FSM9Ttw", details.channel.id)
        assertEquals("Google for Developers", details.channel.name)
        assertEquals(1234L, details.viewCount)
        assertNull("-1 likes means hidden/unknown", details.likeCount)
        assertNull("0 duration (live) means unknown", details.durationSeconds)
        assertTrue(details.isLive)
        assertEquals(TextFormat.HTML, details.descriptionFormat)
        assertEquals(480, details.thumbnails.single().width)
        assertEquals(listOf("Intro" to 0, "Main" to 95), details.chapters.map { it.title to it.startSeconds })
    }

    @Test
    fun channelFeedLinks_tellShortsApart() {
        fun item(path: String) = StreamInfoItem(0, "https://www.youtube.com/$path", "t", StreamType.VIDEO_STREAM).toVideoSummary()

        assertEquals(true, item("shorts/J9OD_v3tduY")?.isShort)
        assertEquals("J9OD_v3tduY", item("shorts/J9OD_v3tduY")?.id)
        assertEquals(false, item("watch?v=89N5SRdfMGA")?.isShort)
    }
}
