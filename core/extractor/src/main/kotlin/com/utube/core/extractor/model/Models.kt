package com.utube.core.extractor.model

import java.time.Instant

data class Thumbnail(
    val url: String,
    /** 0 when unknown. */
    val width: Int,
    /** 0 when unknown. */
    val height: Int,
)

/** A video as it appears in a list (search results, related videos, feeds). */
data class VideoSummary(
    val id: String,
    val title: String,
    val channelName: String?,
    val channelId: String?,
    val thumbnails: List<Thumbnail>,
    /** Null for live streams or when unknown. */
    val durationSeconds: Long?,
    val viewCount: Long?,
    /** Relative text as shown by YouTube, e.g. "3 days ago". */
    val uploadedText: String?,
    val isShort: Boolean,
    val isLive: Boolean,
    val isChannelVerified: Boolean,
    /** Often empty in feeds; search results usually have them. */
    val channelAvatars: List<Thumbnail> = emptyList(),
    /** Exact in channel RSS feeds, approximate (from "3 days ago") elsewhere, null when unknown. */
    val uploadDate: Instant? = null,
)

data class ChannelSummary(
    val id: String,
    val name: String,
    val thumbnails: List<Thumbnail>,
    val subscriberCount: Long?,
    val videoCount: Long?,
    val description: String?,
    val isVerified: Boolean,
)

data class PlaylistSummary(
    val id: String,
    val title: String,
    val uploaderName: String?,
    val thumbnails: List<Thumbnail>,
    val videoCount: Long?,
)

data class ChannelRef(
    /** Canonical `UC…` id, when it could be determined. */
    val id: String?,
    val name: String,
    val avatars: List<Thumbnail>,
    val subscriberCount: Long?,
    val isVerified: Boolean,
)

data class Chapter(val title: String, val startSeconds: Int)

enum class TextFormat { PLAIN, HTML, MARKDOWN }

/** Everything shown on the watch page, apart from the streams themselves. */
data class VideoDetails(
    val id: String,
    val title: String,
    val description: String,
    val descriptionFormat: TextFormat,
    val channel: ChannelRef,
    val thumbnails: List<Thumbnail>,
    val durationSeconds: Long?,
    val viewCount: Long?,
    val likeCount: Long?,
    val uploadDate: Instant?,
    val uploadedText: String?,
    val isLive: Boolean,
    val isShort: Boolean,
    val ageLimit: Int,
    val category: String?,
    val tags: List<String>,
    val chapters: List<Chapter>,
    val related: List<VideoSummary>,
    /** Seek bar previews; null when YouTube has none (live streams, some sources). */
    val storyboard: Storyboard? = null,
)
