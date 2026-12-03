package com.utube.core.player.dash

import com.utube.core.player.audioFormat
import com.utube.core.player.videoFormat
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element

class DashManifestBuilderTest {

    private val video = listOf(videoFormat("vp9", 1080, 60, itag = 303), videoFormat("vp9", 720, itag = 302))
    private val audio = listOf(audioFormat("audio/webm", 143_452))

    private fun parse(xml: String): Element = DocumentBuilderFactory.newInstance()
        .apply { isNamespaceAware = true }
        .newDocumentBuilder()
        .parse(xml.byteInputStream())
        .documentElement

    @Test
    fun manifest_isWellFormedStaticOnDemandDash() {
        val mpd = parse(DashManifestBuilder.build(video, audio, durationMs = 634_566))

        assertEquals("urn:mpeg:dash:schema:mpd:2011", mpd.namespaceURI)
        assertEquals("static", mpd.getAttribute("type"))
        assertEquals("PT634.566S", mpd.getAttribute("mediaPresentationDuration"))
        assertEquals(2, mpd.getElementsByTagName("AdaptationSet").length)
    }

    @Test
    fun representations_carryCodecsSizeAndByteRanges() {
        val mpd = parse(DashManifestBuilder.build(video, audio, durationMs = 1_000))
        val sets = mpd.getElementsByTagName("AdaptationSet")
        val videoSet = sets.item(0) as Element
        val first = videoSet.getElementsByTagName("Representation").item(0) as Element

        assertEquals("video/webm", videoSet.getAttribute("mimeType"))
        assertEquals("v303", first.getAttribute("id"))
        assertEquals("vp9", first.getAttribute("codecs"))
        assertEquals("1080", first.getAttribute("height"))
        assertEquals("60", first.getAttribute("frameRate"))
        val segmentBase = first.getElementsByTagName("SegmentBase").item(0) as Element
        assertEquals("741-2248", segmentBase.getAttribute("indexRange"))
        assertEquals("0-740", (segmentBase.getElementsByTagName("Initialization").item(0) as Element).getAttribute("range"))

        val audioSet = sets.item(1) as Element
        assertEquals("en", audioSet.getAttribute("lang"))
        val channels = audioSet.getElementsByTagName("AudioChannelConfiguration").item(0) as Element
        assertEquals("2", channels.getAttribute("value"))
    }

    @Test
    fun baseUrls_areEscapedAndRoundTrip() {
        val mpd = parse(DashManifestBuilder.build(video, audio, durationMs = 1_000))
        val firstUrl = mpd.getElementsByTagName("BaseURL").item(0).textContent

        assertEquals(video.first().url, firstUrl)
    }

    @Test
    fun isoDuration_padsMillisAndIgnoresLocale() {
        val previous = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale.forLanguageTag("ar-EG"))
            assertEquals("PT5.007S", DashManifestBuilder.isoDuration(5_007))
        } finally {
            java.util.Locale.setDefault(previous)
        }
    }
}
