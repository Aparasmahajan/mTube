package com.utube.core.data.repository

import com.utube.core.extractor.VideoExtractor
import com.utube.core.extractor.model.ChannelPage
import com.utube.core.extractor.model.PageToken
import com.utube.core.extractor.model.PlaylistPage
import com.utube.core.extractor.model.VideoPage
import javax.inject.Inject

/** Public channel and playlist pages from YouTube. */
interface ChannelRepository {
    suspend fun channel(channelId: String): ChannelPage
    suspend fun channelVideosMore(page: PageToken): VideoPage
    suspend fun playlist(playlistId: String): PlaylistPage
    suspend fun playlistMore(page: PageToken): VideoPage
}

internal class DefaultChannelRepository @Inject constructor(
    private val extractor: VideoExtractor,
) : ChannelRepository {
    override suspend fun channel(channelId: String) = extractor.getChannel(channelId)
    override suspend fun channelVideosMore(page: PageToken) = extractor.channelVideosMore(page)
    override suspend fun playlist(playlistId: String) = extractor.getPlaylist(playlistId)
    override suspend fun playlistMore(page: PageToken) = extractor.playlistMore(page)
}
