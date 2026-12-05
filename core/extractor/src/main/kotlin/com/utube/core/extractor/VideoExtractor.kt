package com.utube.core.extractor

import com.utube.core.extractor.model.ChannelPage
import com.utube.core.extractor.model.FeedKind
import com.utube.core.extractor.model.PageToken
import com.utube.core.extractor.model.PlaylistPage
import com.utube.core.extractor.model.ResolvedVideo
import com.utube.core.extractor.model.SearchFilter
import com.utube.core.extractor.model.SearchPage
import com.utube.core.extractor.model.Thumbnail
import com.utube.core.extractor.model.VideoPage
import com.utube.core.extractor.model.VideoSummary

/**
 * Entry point for video data. Implementations are main-safe (they switch to an IO dispatcher)
 * and throw only [ExtractorException] (or [kotlinx.coroutines.CancellationException]).
 */
interface VideoExtractor {

    suspend fun search(query: String, filter: SearchFilter = SearchFilter.ALL): SearchPage

    suspend fun searchMore(page: PageToken): SearchPage

    suspend fun searchSuggestions(query: String): List<String>

    /** First page of a public feed. See [FeedKind] for which feeds currently have content. */
    suspend fun feed(kind: FeedKind): VideoPage

    suspend fun feedMore(page: PageToken): VideoPage

    /**
     * Resolves details and playable streams for [videoId], trying each configured stream source
     * in order until one succeeds.
     */
    suspend fun getVideo(videoId: String): ResolvedVideo

    /** A channel's header and the first page of its Videos tab. */
    suspend fun getChannel(channelId: String): ChannelPage

    /** A channel's avatar images, without its videos (one request where the source allows). */
    suspend fun channelAvatars(channelId: String): List<Thumbnail> = getChannel(channelId).channel.avatars

    /** More of a channel's videos, from [ChannelPage.videos]' next page. */
    suspend fun channelVideosMore(page: PageToken): VideoPage

    /**
     * A channel's latest uploads (about 15) from its public RSS feed: one cheap request with exact
     * upload dates, which is what the subscriptions feed is built from. No durations or view counts.
     */
    suspend fun channelFeed(channelId: String): List<VideoSummary>

    /** A channel's latest Shorts (its Shorts tab), or none where the source has no such tab. */
    suspend fun channelShorts(channelId: String): List<VideoSummary> = emptyList()

    suspend fun getPlaylist(playlistId: String): PlaylistPage

    suspend fun playlistMore(page: PageToken): VideoPage

    /**
     * YouTube's auto-generated mix for [videoId] (playlist `RD<videoId>`): about 25 videos it
     * considers close to that one, the seed first. The local "For you" feed is built from these.
     */
    suspend fun mix(videoId: String): List<VideoSummary> = getPlaylist("RD$videoId").videos.items
}
