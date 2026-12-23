package com.utube.core.extractor

import com.utube.core.extractor.account.InnerTubeWebClient
import com.utube.core.extractor.model.FeedKind
import com.utube.core.extractor.model.SearchFilter
import com.utube.core.extractor.model.SearchItem
import com.utube.core.extractor.newpipe.NewPipeInitializer
import com.utube.core.extractor.newpipe.NewPipeStreamSource
import com.utube.core.extractor.newpipe.NewPipeVideoExtractor
import com.utube.core.extractor.newpipe.OkHttpDownloader
import com.utube.core.extractor.related.InnerTubeRelated
import com.utube.core.extractor.shorts.InnerTubeShorts
import com.utube.core.extractor.stream.FallbackStreamResolver
import com.utube.core.network.UserAgents
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper

/**
 * Hits the real YouTube. Skipped by default; run with
 * `./gradlew :core:extractor:testDebugUnitTest -PliveTests=true --tests '*LiveExtractionTest*'`.
 */
class LiveExtractionTest {

    private val client = OkHttpClient()
    private val initializer = NewPipeInitializer(OkHttpDownloader(client))
    private val extractor = NewPipeVideoExtractor(
        initializer,
        FallbackStreamResolver(listOf(NewPipeStreamSource(initializer, Dispatchers.IO))),
        InnerTubeShorts(InnerTubeWebClient(client, Dispatchers.IO)),
        InnerTubeRelated(InnerTubeWebClient(client, Dispatchers.IO)),
        Dispatchers.IO,
    )

    @Before
    fun onlyWhenEnabled() = assumeTrue("live tests disabled", System.getProperty("utube.liveTests") == "true")

    @Test
    fun search_returnsVideosAndPaginates() = runBlocking {
        val page = extractor.search("nasa", SearchFilter.VIDEOS)
        val videos = page.items.filterIsInstance<SearchItem.Video>()
        println("search: ${page.items.size} items, ${videos.size} videos, next=${page.nextPage != null}")

        assertTrue("expected several videos", videos.size >= 5)
        assertTrue(videos.all { YouTubeIds.isVideoId(it.video.id) })

        val more = extractor.searchMore(assertNotNullAndGet(page.nextPage))
        println("search page 2: ${more.items.size} items")
        assertTrue(more.items.isNotEmpty())
    }

    @Test
    fun feeds_homeFeedsHaveVideosAndLivePaginates() = runBlocking {
        for (kind in FeedKind.entries) {
            val page = runCatching { extractor.feed(kind) }
            println("feed $kind: ${page.map { "${it.items.size} items, next=${it.nextPage != null}" }.getOrElse { "FAILED $it" }}")
        }
        // The feeds the home screen shows by default must have content.
        for (kind in listOf(FeedKind.GAMING, FeedKind.PODCASTS, FeedKind.LIVE)) {
            assertTrue("$kind was empty", extractor.feed(kind).items.isNotEmpty())
        }
        val live = extractor.feed(FeedKind.LIVE)
        val more = extractor.feedMore(assertNotNullAndGet(live.nextPage))
        println("live page 2: ${more.items.size} items")
        assertTrue(more.items.isNotEmpty())
    }

    @Test
    fun channel_pageFeedAndPlaylist() = runBlocking {
        val blender = "UCSMOQeBJ2RAnuFungnQOxLg" // Blender
        val page = extractor.getChannel(blender)
        println("channel ${page.channel.name}: subs=${page.channel.subscriberCount}, avatars=${page.channel.avatars.size}, banners=${page.channel.banners.size}, videos=${page.videos.items.size}, next=${page.videos.nextPage != null}")
        assertTrue(page.videos.items.isNotEmpty())
        val more = extractor.channelVideosMore(assertNotNullAndGet(page.videos.nextPage))
        println("channel page 2: ${more.items.size}")
        assertTrue(more.items.isNotEmpty())

        val feed = extractor.channelFeed(blender)
        println("rss: ${feed.size} items, first=${feed.firstOrNull()?.let { "${it.title} @ ${it.uploadDate} (${it.uploadedText}) ch=${it.channelId} thumbs=${it.thumbnails.size}" }}")
        assertTrue(feed.isNotEmpty())
        assertTrue("RSS items have exact dates", feed.all { it.uploadDate != null })

        val playlist = extractor.getPlaylist("PLa1F2ddGya_-UvuAqHAksYnB0qL9yWDO6") // Blender Fundamentals
        println("playlist ${playlist.title}: ${playlist.videoCount} videos, first page ${playlist.videos.items.size}")
        assertTrue(playlist.videos.items.isNotEmpty())
    }

    @Test
    fun suggestions_areReturned() = runBlocking {
        val suggestions = extractor.searchSuggestions("kotlin corout")
        println("suggestions: $suggestions")
        assertTrue(suggestions.isNotEmpty())
    }

    @Test
    fun oldVideo_resolvesWithPlayableStreams() = runBlocking {
        val video = extractor.getVideo(ME_AT_THE_ZOO)
        report(video)

        assertEquals(ME_AT_THE_ZOO, video.details.id)
        assertTrue(video.details.title.isNotBlank())
        assertTrue(video.streams.isPlayable)
        assertStreamServesBytes(video.streams.audio.firstOrNull()?.url ?: video.streams.muxed.first().url)
    }

    @Test
    fun hdVideo_hasAtLeast1080pAndServesBytes() = runBlocking {
        val video = extractor.getVideo(BIG_BUCK_BUNNY_4K)
        report(video)

        assertTrue("max height was ${video.streams.maxHeight}", (video.streams.maxHeight ?: 0) >= 1080)
        val best1080 = video.streams.videoOnly.first { (it.height ?: 0) <= 1080 }
        assertStreamServesBytes(best1080.url)
        // core:player builds its DASH manifest from these; every adaptive format needs them.
        assertTrue(video.streams.videoOnly.all { it.initRange != null && it.indexRange != null && (it.durationMs ?: 0) > 0 })
        assertTrue(video.streams.audio.all { it.initRange != null && it.indexRange != null && (it.durationMs ?: 0) > 0 })
        assertStreamServesBytes(video.streams.audio.first().url)
    }

    @Test
    fun commentsStoryboardCaptionsAndShortsSearch() = runBlocking {
        val comments = extractor.comments(BIG_BUCK_BUNNY_4K)
        println("comments: ${comments.items.size} of ${comments.totalCount}, next=${comments.nextPage != null}, first=${comments.items.firstOrNull()?.let { "${it.author}: ${it.text.take(60)} likes=${it.likeCount} replies=${it.replyCount}" }}")
        assertTrue(comments.items.isNotEmpty())
        comments.items.firstOrNull { it.replies != null }?.let { println("replies: ${extractor.commentsMore(it.replies!!).items.size}") }

        val video = extractor.getVideo(ME_AT_THE_ZOO)
        println("storyboard: ${video.details.storyboard?.copy(urls = emptyList())} sheets=${video.details.storyboard?.urls?.size}")
        println("caption tracks: ${video.streams.subtitles.map { "${it.language}/${it.mimeType}/auto=${it.isAutoGenerated}" }}")
        video.streams.subtitles.firstOrNull()?.let { track ->
            println("captions: ${runCatching { extractor.captions(track).take(3) }}")
        }
        listOf(BIG_BUCK_BUNNY_4K, "dQw4w9WgXcQ").forEach { id ->
            val around = extractor.mix(id)
            println("around $id: ${around.size}, with views=${around.count { it.viewCount != null }}, first=${around.take(3).map { it.title }}")
            assertTrue("only ${around.size} videos around $id", around.size >= 10)
        }
        println("storyboard 4K: ${extractor.getVideo(BIG_BUCK_BUNNY_4K).details.storyboard?.copy(urls = emptyList())}")
    }

    @Test
    fun shorts_feedGoesOnWithNewOnes_andSearchFindsThem() = runBlocking {
        val first = extractor.shortsFeed()
        val second = extractor.shortsFeedMore(assertNotNullAndGet(first.nextPage))
        val repeated = first.items.map { it.id }.toSet() intersect second.items.map { it.id }.toSet()
        println("shorts: ${first.items.size} then ${second.items.size}, repeated=${repeated.size}, titled=${(first.items + second.items).count { it.title.isNotBlank() }}")
        assertTrue(first.items.size >= 5 && second.items.size - repeated.size >= 3)

        val seeded = extractor.shortsFeed(first.items.first().id)
        println("seeded shorts: ${seeded.items.size}")
        assertTrue(seeded.items.isNotEmpty())

        val found = extractor.searchShorts("blender")
        println("shorts search: ${found.size}, with views=${found.count { it.viewCount != null }}, with thumbnails=${found.count { it.thumbnails.isNotEmpty() }}, first=${found.firstOrNull()?.title}")
        assertTrue(found.size >= 5)
    }

    private fun report(video: com.utube.core.extractor.model.ResolvedVideo) {
        val s = video.streams
        println(
            "${video.details.id} '${video.details.title}' via ${video.source}: " +
                "videoOnly=${s.videoOnly.size} (max ${s.maxHeight}p, labels=${s.videoOnly.map { it.label }.distinct()}), " +
                "muxed=${s.muxed.size}, audio=${s.audio.size}, subtitles=${s.subtitles.size}, " +
                "dash=${s.dashManifestUrl != null}, hls=${s.hlsManifestUrl != null}, " +
                "chapters=${video.details.chapters.size}, related=${video.details.related.size}",
        )
    }

    /**
     * Fetches the first KiB with each candidate User-Agent and records which ones googlevideo
     * accepts. Phase 2 configures ExoPlayer's data source with an accepted one.
     */
    private fun assertStreamServesBytes(url: String) {
        val agents = mapOf(
            "desktop" to UserAgents.DESKTOP,
            "visionOS" to YoutubeParsingHelper.getVisionOsUserAgent(null),
        )
        val codes = agents.mapValues { (_, agent) ->
            client.newCall(
                Request.Builder().url(url).header("Range", "bytes=0-1023").header("User-Agent", agent).build(),
            ).execute().use { it.code }
        }
        println("range request status by user agent: $codes  (${url.substringBefore('?')})")
        assertTrue("no user agent got 200/206: $codes", codes.values.any { it == 200 || it == 206 })
    }

    private fun <T : Any> assertNotNullAndGet(value: T?): T {
        assertNotNull(value)
        return value!!
    }

    private companion object {
        const val ME_AT_THE_ZOO = "jNQXAC9IVRw"
        const val BIG_BUCK_BUNNY_4K = "aqz-KE-bpKQ"
    }
}
