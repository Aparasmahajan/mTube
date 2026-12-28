package com.utube.core.ui.component

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import com.utube.core.extractor.model.VideoSummary

/** Watched fraction per video id, provided by the app from watch history. */
val LocalWatchProgress = compositionLocalOf<Map<String, Float>> { emptyMap() }

/** Ids of the videos in "Liked videos", provided by the app. */
val LocalLikedVideos = compositionLocalOf<Set<String>> { emptySet() }

/** True while a video is in the app's player, open or floating: feeds don't play anything then. */
val LocalPlayerInUse = compositionLocalOf { false }

/** Library actions offered in every video's ⋮ menu; the app shell implements them. */
interface VideoActions {
    fun saveToWatchLater(video: VideoSummary)

    /** Opens the "Save video to…" sheet. */
    fun saveToPlaylist(video: VideoSummary)

    /** Puts the video in "Liked videos", or takes it out. */
    fun toggleLike(video: VideoSummary)

    /** Opens the video's comments over the feed. */
    fun openComments(video: VideoSummary)

    /** Takes the video out of the feeds, for good. */
    fun notInterested(video: VideoSummary)

    /** Takes the video's channel out of the feeds, for good. */
    fun dontRecommendChannel(video: VideoSummary)
}

val LocalVideoActions = staticCompositionLocalOf<VideoActions?> { null }
