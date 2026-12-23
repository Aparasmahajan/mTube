package com.utube.core.data.model

import java.time.Instant

/** A channel the user follows locally (no account). */
data class Subscription(
    val channelId: String,
    val name: String,
    val avatarUrl: String?,
    val subscribedAt: Instant,
)

/** Just enough of a video to list it offline: history, playlists, the subscription feed. */
data class SavedVideo(
    val videoId: String,
    val title: String,
    val channelName: String?,
    val channelId: String?,
    val thumbnailUrl: String?,
    val durationSeconds: Long?,
)

data class HistoryEntry(
    val video: SavedVideo,
    val watchedAt: Instant,
    /** Where playback stopped. */
    val positionMs: Long,
)

data class Playlist(
    val id: Long,
    val name: String,
    val videoCount: Int,
    /** Thumbnail of the first video, for the playlist tile. */
    val thumbnailUrl: String?,
    val updatedAt: Instant,
) {
    val isWatchLater: Boolean get() = id == WATCH_LATER_ID
    val isLiked: Boolean get() = id == LIKED_ID

    /** Watch later and Liked videos: always there, and named by the app. */
    val isBuiltIn: Boolean get() = isWatchLater || isLiked

    companion object {
        /** Built in and can't be deleted, like YouTube's. */
        const val WATCH_LATER_ID = 1L

        /** Below zero, so it can't meet the id of a playlist the user made. */
        const val LIKED_ID = -1L
    }
}

data class PlaylistItem(val playlistId: Long, val video: SavedVideo, val position: Int)

fun SavedVideo.toSummary() = com.utube.core.extractor.model.VideoSummary(
    id = videoId,
    title = title,
    channelName = channelName,
    channelId = channelId,
    thumbnails = listOfNotNull(thumbnailUrl).map { com.utube.core.extractor.model.Thumbnail(it, 0, 0) },
    durationSeconds = durationSeconds,
    viewCount = null,
    uploadedText = null,
    isShort = false,
    isLive = false,
    isChannelVerified = false,
)

fun com.utube.core.extractor.model.VideoSummary.toSaved() = SavedVideo(
    videoId = id,
    title = title,
    channelName = channelName,
    channelId = channelId,
    thumbnailUrl = thumbnails.savedThumbnail(),
    durationSeconds = durationSeconds,
)

fun com.utube.core.extractor.model.VideoDetails.toSaved() = SavedVideo(
    videoId = id,
    title = title,
    channelName = channel.name,
    channelId = channel.id,
    thumbnailUrl = thumbnails.savedThumbnail(),
    durationSeconds = durationSeconds,
)

/** A mid-size thumbnail: enough for lists, light to store. */
private fun List<com.utube.core.extractor.model.Thumbnail>.savedThumbnail(): String? =
    filter { it.width in 1..800 }.maxByOrNull { it.width }?.url ?: firstOrNull()?.url
