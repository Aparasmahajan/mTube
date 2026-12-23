package com.utube.core.extractor.related

import com.utube.core.extractor.ExtractorException
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** Trimmed from real responses of December 2026. */
class InnerTubeRelatedTest {

    private val related = """"secondaryResults":{"secondaryResults":{"results":[
        {"lockupViewModel":{"contentId":"9HEkdFzHLHs","contentType":"LOCKUP_CONTENT_TYPE_VIDEO","metadata":{"lockupMetadataViewModel":{"title":{"content":"A Folded Wish"},
          "metadata":{"contentMetadataViewModel":{"metadataRows":[{"metadataParts":[{"text":{"content":"Artmoeba Productions"}}]},
          {"metadataParts":[{"text":{"content":"40M"},"accessibilityLabel":"40 million views"},{"text":{"content":"6y ago"},"accessibilityLabel":"6 years ago"}]}]}}}}}},
        {"lockupViewModel":{"contentId":"PLx","contentType":"LOCKUP_CONTENT_TYPE_PLAYLIST"}}]}}"""

    private fun parse(page: String) = InnerTubeRelated.parse(Json.parseToJsonElement("""{"contents":{"twoColumnWatchNextResults":{$page}}}"""))

    @Test
    fun withoutAMix_givesTheRelatedVideos() {
        val video = parse(related).single()

        assertEquals("9HEkdFzHLHs", video.id)
        assertEquals("Artmoeba Productions", video.channelName)
        assertEquals(40_000_000L, video.viewCount)
        assertEquals("6 years ago", video.uploadedText)
    }

    @Test
    fun aMixAndRelatedVideos_takeTurns() {
        fun item(id: String) = """{"playlistPanelVideoRenderer":{"videoId":"$id","title":{"simpleText":"Song"},"lengthText":{"simpleText":"3:18"},
            "longBylineText":{"runs":[{"text":"Singer","navigationEndpoint":{"browseEndpoint":{"browseId":"UCmvtGezn6LpfUN1QW0aEaTg"}}}]}}}"""
        val videos = parse(""""playlist":{"playlist":{"contents":[${item("a")},${item("b")}]}},$related""")

        assertEquals(listOf("a", "9HEkdFzHLHs", "b"), videos.map { it.id })
        assertEquals("Singer", videos[0].channelName)
        assertEquals(198L, videos[0].durationSeconds)
    }

    @Test
    fun anUnknownResponse_isAnErrorAndNotAnEmptyFeed() {
        assertThrows(ExtractorException.ParsingFailed::class.java) { InnerTubeRelated.parse(Json.parseToJsonElement("{}")) }
    }
}
