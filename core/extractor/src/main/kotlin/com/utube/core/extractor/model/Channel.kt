package com.utube.core.extractor.model

/** A channel's header, as shown at the top of its page. */
data class ChannelDetails(
    val id: String,
    val name: String,
    val avatars: List<Thumbnail>,
    val banners: List<Thumbnail>,
    val subscriberCount: Long?,
    val description: String?,
    val isVerified: Boolean,
)

/** A channel page: its header and the first page of its Videos tab. */
data class ChannelPage(
    val channel: ChannelDetails,
    val videos: VideoPage,
)

/** A public YouTube playlist and its first page of videos. */
data class PlaylistPage(
    val id: String,
    val title: String,
    val uploaderName: String?,
    val thumbnails: List<Thumbnail>,
    val videoCount: Long?,
    val videos: VideoPage,
)
