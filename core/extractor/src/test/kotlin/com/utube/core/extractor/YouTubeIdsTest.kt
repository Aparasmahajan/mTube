package com.utube.core.extractor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeIdsTest {

    private val id = "dQw4w9WgXcQ"

    @Test
    fun extractVideoId_acceptsCommonForms() {
        listOf(
            id,
            "  $id  ",
            "https://www.youtube.com/watch?v=$id",
            "https://www.youtube.com/watch?feature=share&v=$id&t=42",
            "youtube.com/watch?v=$id",
            "https://m.youtube.com/watch?v=$id",
            "https://music.youtube.com/watch?v=$id&list=RDAMVM$id",
            "https://youtu.be/$id",
            "https://youtu.be/$id?si=abc",
            "https://www.youtube.com/shorts/$id",
            "https://www.youtube.com/embed/$id?start=10",
            "https://www.youtube-nocookie.com/embed/$id",
            "https://www.youtube.com/live/$id?feature=share",
        ).forEach { input -> assertEquals(input, id, YouTubeIds.extractVideoId(input)) }
    }

    @Test
    fun extractVideoId_rejectsNonVideos() {
        listOf(
            "",
            "short",
            "dQw4w9WgXcQX", // 12 chars
            "https://www.youtube.com/channel/UC_x5XG1OV2P6uZZ5FSM9Ttw",
            "https://www.youtube.com/watch?list=PL123",
            "https://example.com/watch?v=$id",
            "https://www.youtube.com/watch?v=bad id here",
        ).forEach { input -> assertNull(input, YouTubeIds.extractVideoId(input)) }
    }

    @Test
    fun extractChannelId_handlesIdsPrefixesAndUrls() {
        val channel = "UC_x5XG1OV2P6uZZ5FSM9Ttw"
        assertEquals(channel, YouTubeIds.extractChannelId(channel))
        assertEquals(channel, YouTubeIds.extractChannelId("channel/$channel"))
        assertEquals(channel, YouTubeIds.extractChannelId("https://www.youtube.com/channel/$channel"))
        assertEquals(channel, YouTubeIds.extractChannelId("https://www.youtube.com/channel/$channel/videos"))
        assertNull(YouTubeIds.extractChannelId("https://www.youtube.com/@GoogleDevelopers"))
        assertNull(YouTubeIds.extractChannelId(null))
    }

    @Test
    fun extractPlaylistId_readsListParameter() {
        assertEquals("PL123abc", YouTubeIds.extractPlaylistId("https://www.youtube.com/playlist?list=PL123abc"))
        assertEquals("PL9", YouTubeIds.extractPlaylistId("https://www.youtube.com/watch?v=$id&list=PL9"))
        assertNull(YouTubeIds.extractPlaylistId("https://www.youtube.com/watch?v=$id"))
    }
}
