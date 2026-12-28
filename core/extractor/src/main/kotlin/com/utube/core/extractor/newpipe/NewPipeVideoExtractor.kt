package com.utube.core.extractor.newpipe

import com.utube.core.extractor.VideoExtractor
import com.utube.core.extractor.YouTubeIds
import com.utube.core.extractor.di.ExtractorDispatcher
import com.utube.core.extractor.model.CaptionCue
import com.utube.core.extractor.model.ChannelDetails
import com.utube.core.extractor.model.ChannelPage
import com.utube.core.extractor.model.CommentPage
import com.utube.core.extractor.model.FeedKind
import com.utube.core.extractor.model.PageToken
import com.utube.core.extractor.model.PlaylistPage
import com.utube.core.extractor.model.ResolvedVideo
import com.utube.core.extractor.model.SearchFilter
import com.utube.core.extractor.model.SearchPage
import com.utube.core.extractor.model.SubtitleTrack
import com.utube.core.extractor.model.Thumbnail
import com.utube.core.extractor.model.VideoLink
import com.utube.core.extractor.model.VideoPage
import com.utube.core.extractor.model.VideoSummary
import com.utube.core.extractor.related.InnerTubeRelated
import com.utube.core.extractor.shorts.InnerTubeShorts
import com.utube.core.extractor.stream.FallbackStreamResolver
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.runInterruptible
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.comments.CommentsInfo
import org.schabi.newpipe.extractor.feed.FeedInfo
import org.schabi.newpipe.extractor.kiosk.KioskInfo
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.linkhandler.SearchQueryHandler
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import kotlin.coroutines.cancellation.CancellationException

@Singleton
internal class NewPipeVideoExtractor @Inject constructor(
    private val initializer: NewPipeInitializer,
    private val resolver: FallbackStreamResolver,
    private val shorts: InnerTubeShorts,
    private val related: InnerTubeRelated,
    @ExtractorDispatcher private val dispatcher: CoroutineDispatcher,
) : VideoExtractor {

    private val youtube get() = ServiceList.YouTube

    override suspend fun search(query: String, filter: SearchFilter): SearchPage = io {
        val handler = youtube.searchQHFactory.fromQuery(query, filter.contentFilters(), "")
        val info = SearchInfo.getInfo(youtube, handler)
        SearchPage(
            items = info.relatedItems.orEmpty().mapNotNull { it.toSearchItem() },
            nextPage = info.nextPage?.takeIf { info.hasNextPage() }?.let { PageToken(SearchContinuation(handler, it)) },
            suggestion = info.searchSuggestion?.takeIf { it.isNotBlank() },
            isCorrected = info.isCorrectedSearch,
        )
    }

    override suspend fun searchMore(page: PageToken): SearchPage {
        val continuation = requireNotNull(page.value as? SearchContinuation) { "Not a search page token" }
        return io {
            val result = SearchInfo.getMoreItems(youtube, continuation.handler, continuation.page)
            SearchPage(
                items = result.items.orEmpty().mapNotNull { it.toSearchItem() },
                nextPage = result.nextPage?.takeIf { result.hasNextPage() }
                    ?.let { PageToken(SearchContinuation(continuation.handler, it)) },
                suggestion = null,
                isCorrected = false,
            )
        }
    }

    override suspend fun searchSuggestions(query: String): List<String> =
        if (query.isBlank()) emptyList() else io { youtube.suggestionExtractor.suggestionList(query).orEmpty() }

    override suspend fun feed(kind: FeedKind): VideoPage = io {
        val extractor = youtube.kioskList.getExtractorById(kind.kioskId, null)
        extractor.fetchPage()
        val info = KioskInfo.getInfo(extractor)
        VideoPage(
            items = info.relatedItems.orEmpty().mapNotNull { it.toVideoSummary() },
            nextPage = info.nextPage?.takeIf { info.hasNextPage() }?.let { PageToken(FeedContinuation(info.url, it)) },
        )
    }

    override suspend fun feedMore(page: PageToken): VideoPage {
        val continuation = requireNotNull(page.value as? FeedContinuation) { "Not a feed page token" }
        return io {
            val result = KioskInfo.getMoreItems(youtube, continuation.url, continuation.page)
            VideoPage(
                items = result.items.orEmpty().filterIsInstance<StreamInfoItem>().mapNotNull { it.toVideoSummary() },
                nextPage = result.nextPage?.takeIf { result.hasNextPage() }
                    ?.let { PageToken(FeedContinuation(continuation.url, it)) },
            )
        }
    }

    override suspend fun getVideo(videoId: String): ResolvedVideo {
        require(YouTubeIds.isVideoId(videoId)) { "Not a YouTube video id: $videoId" }
        return resolver.resolve(videoId)
    }

    override suspend fun channelAvatars(channelId: String): List<Thumbnail> {
        require(YouTubeIds.isChannelId(channelId)) { "Not a YouTube channel id: $channelId" }
        return io { ChannelInfo.getInfo(youtube, YouTubeIds.channelUrl(channelId)).avatars.orEmpty().toThumbnails() }
    }

    override suspend fun getChannel(channelId: String): ChannelPage {
        require(YouTubeIds.isChannelId(channelId)) { "Not a YouTube channel id: $channelId" }
        return io {
            val info = ChannelInfo.getInfo(youtube, YouTubeIds.channelUrl(channelId))
            val videosTab = info.tabs.orEmpty().firstOrNull { ChannelTabs.VIDEOS in it.contentFilters.orEmpty() }
            val videos = videosTab?.let { tab ->
                val tabInfo = ChannelTabInfo.getInfo(youtube, tab)
                VideoPage(
                    items = tabInfo.relatedItems.orEmpty().filterIsInstance<StreamInfoItem>().mapNotNull { it.toVideoSummary() },
                    nextPage = tabInfo.nextPage?.takeIf { tabInfo.hasNextPage() }?.let { PageToken(ChannelContinuation(tab, it)) },
                )
            } ?: VideoPage(emptyList(), null)
            ChannelPage(
                channel = ChannelDetails(
                    id = channelId,
                    name = info.name,
                    avatars = info.avatars.orEmpty().toThumbnails(),
                    banners = info.banners.orEmpty().toThumbnails(),
                    subscriberCount = info.subscriberCount.takeIf { it >= 0 },
                    description = info.description?.takeIf { it.isNotBlank() },
                    isVerified = info.isVerified,
                ),
                videos = videos,
            )
        }
    }

    override suspend fun channelVideosMore(page: PageToken): VideoPage {
        val continuation = requireNotNull(page.value as? ChannelContinuation) { "Not a channel page token" }
        return io {
            val result = ChannelTabInfo.getMoreItems(youtube, continuation.tab, continuation.page)
            VideoPage(
                items = result.items.orEmpty().filterIsInstance<StreamInfoItem>().mapNotNull { it.toVideoSummary() },
                nextPage = result.nextPage?.takeIf { result.hasNextPage() }
                    ?.let { PageToken(ChannelContinuation(continuation.tab, it)) },
            )
        }
    }

    override suspend fun channelShorts(channelId: String): List<VideoSummary> {
        require(YouTubeIds.isChannelId(channelId)) { "Not a YouTube channel id: $channelId" }
        return io {
            val info = ChannelInfo.getInfo(youtube, YouTubeIds.channelUrl(channelId))
            val tab = info.tabs.orEmpty().firstOrNull { ChannelTabs.SHORTS in it.contentFilters.orEmpty() }
                ?: return@io emptyList()
            val avatars = info.avatars.orEmpty().toThumbnails()
            ChannelTabInfo.getInfo(youtube, tab).relatedItems.orEmpty()
                .filterIsInstance<StreamInfoItem>()
                .mapNotNull { it.toVideoSummary() }
                // Shorts tab items carry neither the channel nor the short flag.
                .map {
                    it.copy(
                        isShort = true,
                        channelId = it.channelId ?: channelId,
                        channelName = it.channelName ?: info.name,
                        channelAvatars = it.channelAvatars.ifEmpty { avatars },
                    )
                }
        }
    }

    override suspend fun channelFeed(channelId: String): List<VideoSummary> {
        require(YouTubeIds.isChannelId(channelId)) { "Not a YouTube channel id: $channelId" }
        return io {
            FeedInfo.getInfo(youtube, YouTubeIds.channelUrl(channelId)).relatedItems.orEmpty()
                .mapNotNull { it.toVideoSummary() }
                // RSS items carry the channel only in the feed header.
                .map { if (it.channelId == null) it.copy(channelId = channelId) else it }
        }
    }

    override suspend fun shortsFeed(seedVideoId: String?): VideoPage = shorts.feed(seedVideoId)

    override suspend fun shortsFeedMore(page: PageToken): VideoPage = shorts.more(page)

    override suspend fun fullVideoOf(shortId: String): VideoLink? = shorts.fullVideoOf(shortId)

    override suspend fun searchShorts(query: String): List<VideoSummary> = shorts.search(query)

    override suspend fun comments(videoId: String): CommentPage {
        require(YouTubeIds.isVideoId(videoId)) { "Not a YouTube video id: $videoId" }
        return io {
            val url = YouTubeIds.watchUrl(videoId)
            val info = CommentsInfo.getInfo(youtube, url)
            CommentPage(
                items = info.relatedItems.orEmpty().map { it.toComment(url) },
                nextPage = info.nextPage?.takeIf { info.hasNextPage() }?.let { PageToken(CommentContinuation(url, it)) },
                totalCount = info.commentsCount.takeIf { it >= 0 }?.toLong(),
                isDisabled = info.isCommentsDisabled,
            )
        }
    }

    override suspend fun commentsMore(page: PageToken): CommentPage {
        val continuation = requireNotNull(page.value as? CommentContinuation) { "Not a comments page token" }
        return io {
            val result = CommentsInfo.getMoreItems(youtube, continuation.url, continuation.page)
            CommentPage(
                items = result.items.orEmpty().map { it.toComment(continuation.url) },
                nextPage = result.nextPage?.takeIf { result.hasNextPage() }
                    ?.let { PageToken(CommentContinuation(continuation.url, it)) },
            )
        }
    }

    override suspend fun captions(track: SubtitleTrack): List<CaptionCue> = io {
        CaptionParser.parse(NewPipe.getDownloader().get(CaptionParser.json3Url(track.url)).responseBody())
    }

    override suspend fun getPlaylist(playlistId: String): PlaylistPage = io {
        val url = "https://www.youtube.com/playlist?list=$playlistId"
        val info = PlaylistInfo.getInfo(youtube, url)
        PlaylistPage(
            id = playlistId,
            title = info.name,
            uploaderName = info.uploaderName?.takeIf { it.isNotBlank() },
            thumbnails = info.thumbnails.orEmpty().toThumbnails(),
            videoCount = info.streamCount.takeIf { it >= 0 },
            videos = VideoPage(
                items = info.relatedItems.orEmpty().mapNotNull { it.toVideoSummary() },
                nextPage = info.nextPage?.takeIf { info.hasNextPage() }?.let { PageToken(PlaylistContinuation(url, it)) },
            ),
        )
    }

    override suspend fun playlistMore(page: PageToken): VideoPage {
        val continuation = requireNotNull(page.value as? PlaylistContinuation) { "Not a playlist page token" }
        return io {
            val result = PlaylistInfo.getMoreItems(youtube, continuation.url, continuation.page)
            VideoPage(
                items = result.items.orEmpty().mapNotNull { it.toVideoSummary() },
                nextPage = result.nextPage?.takeIf { result.hasNextPage() }
                    ?.let { PageToken(PlaylistContinuation(continuation.url, it)) },
            )
        }
    }

    override suspend fun mix(videoId: String): List<VideoSummary> {
        require(YouTubeIds.isVideoId(videoId)) { "Not a YouTube video id: $videoId" }
        return related.around(videoId)
    }

    /** Runs blocking NewPipe work off the caller's thread and normalises its exceptions. */
    private suspend fun <T> io(block: () -> T): T = try {
        runInterruptible(dispatcher) {
            initializer.ensureInitialized()
            block()
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        throw e.toExtractorException()
    }

    private class SearchContinuation(val handler: SearchQueryHandler, val page: Page)

    private class FeedContinuation(val url: String, val page: Page)

    private class ChannelContinuation(val tab: ListLinkHandler, val page: Page)

    private class PlaylistContinuation(val url: String, val page: Page)

    internal class CommentContinuation(val url: String, val page: Page)

    private fun SearchFilter.contentFilters(): List<String> = when (this) {
        SearchFilter.ALL -> emptyList()
        SearchFilter.VIDEOS -> listOf(YoutubeSearchQueryHandlerFactory.VIDEOS)
        SearchFilter.CHANNELS -> listOf(YoutubeSearchQueryHandlerFactory.CHANNELS)
        SearchFilter.PLAYLISTS -> listOf(YoutubeSearchQueryHandlerFactory.PLAYLISTS)
    }
}

