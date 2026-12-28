package com.utube.core.extractor.shorts

import com.utube.core.extractor.account.AccountParser
import com.utube.core.extractor.model.VideoLink
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Trimmed from real responses of December 2026. */
class InnerTubeShortsTest {

    @Test
    fun sequence_keepsShortsWithAndWithoutDetails_andTheNextPage() {
        val page = InnerTubeShorts.parse(
            Json.parseToJsonElement(
                """{"entries":[
                {"command":{"reelWatchEndpoint":{"videoId":"69cVnrGL0NQ","thumbnail":{"thumbnails":[{"url":"https://i.ytimg.com/vi/69cVnrGL0NQ/frame0.jpg","width":720,"height":1280}]},
                  "unserializedPrefetchData":{"playerResponse":{"videoDetails":{"title":"LEGO","author":"Builder","channelId":"UCF_3_OQt1eiT_qA88oJxEzQ","lengthSeconds":"29"}}}}}},
                {"command":{"reelWatchEndpoint":{"videoId":"qFC9YgMK9Ao"}}},
                {"command":{"adEndpoint":{}}}],
                "continuationEndpoint":{"continuationCommand":{"token":"next"}}}""",
            ),
        )

        assertEquals(listOf("69cVnrGL0NQ", "qFC9YgMK9Ao"), page.items.map { it.id })
        assertEquals("LEGO", page.items[0].title)
        assertEquals("Builder", page.items[0].channelName)
        assertEquals(29L, page.items[0].durationSeconds)
        assertEquals("", page.items[1].title)
        assertEquals("https://i.ytimg.com/vi/qFC9YgMK9Ao/frame0.jpg", page.items[1].thumbnails.single().url)
        assertNotNull(page.nextPage)
        assertNull(InnerTubeShorts.parse(Json.parseToJsonElement("{}")).nextPage)
    }

    @Test
    fun seedParams_wrapTheVideoId() {
        assertEquals("Cgs2OWNWbnJHTDBOUSoCGAZQGWgA", InnerTubeShorts.seedParams("69cVnrGL0NQ"))
    }

    @Test
    fun searchCards_readViewsFromTheSecondRow() {
        val short = AccountParser.shortsLockup(
            Json.parseToJsonElement(
                """{"entityId":"shorts-shelf-item-7TkjUH3uCWA",
                "overlayMetadata":{"primaryText":{"content":"Funny"},"secondRow":{"metadataParts":[{"text":{"content":"2.9M views · 1mo ago"}}]}},
                "thumbnailViewModel":{"thumbnailViewModel":{"image":{"sources":[{"url":"https://i.ytimg.com/x.jpg","width":405,"height":720}]}}}}""",
            ),
        )

        assertEquals("7TkjUH3uCWA", short?.id)
        assertEquals(2_900_000L, short?.viewCount)
        assertEquals("https://i.ytimg.com/x.jpg", short?.thumbnails?.single()?.url)
    }

    @Test
    fun fullVideo_isTheCreatorsLink_notOtherButtons() {
        fun overlay(id: String) = Json.parseToJsonElement(
            """{"overlay":{"reelPlayerOverlayRenderer":{"playerOverlay":{"reelPlayerOverlayViewModel":{"metapanel":{"reelMetapanelViewModel":{
            "metadataItems":[{"reelCarouselViewModel":{"buttonViewModels":[{"reelCarouselButtonViewModel":{"buttonViewModel":{"buttonViewModel":{
            "onTap":{"innertubeCommand":{"watchEndpoint":{"videoId":"j2GjquuWR4s"}}},"accessibilityId":"$id",
            "titleFormatted":{"content":"The whole match"}}}}}]}}]}}}}}}}""",
        )

        assertEquals(VideoLink("j2GjquuWR4s", "The whole match"), InnerTubeShorts.parseFullVideo(overlay("id.reel_multi_format_link")))
        assertNull(InnerTubeShorts.parseFullVideo(overlay("id.reel_something_else")))
        assertNull(InnerTubeShorts.parseFullVideo(Json.parseToJsonElement("{}")))
    }
}
