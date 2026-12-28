package com.utube.core.extractor.model

/**
 * Account-free video feeds that YouTube still publishes.
 *
 * YouTube removed its general Trending page in 2025, so there is no "trending" entry. As of
 * December 2026, [MUSIC] and [MOVIES] often come back empty; callers should handle empty pages.
 */
enum class FeedKind(internal val kioskId: String) {
    GAMING("trending_gaming"),
    PODCASTS("trending_podcasts_episodes"),
    LIVE("live"),
    MUSIC("trending_music"),
    MOVIES("trending_movies_and_shows"),
}

data class VideoPage(
    val items: List<VideoSummary>,
    /** Pass to the matching `…More` call to load the next page; null at the end. */
    val nextPage: PageToken?,
)

/** A link to another video, by its title. */
data class VideoLink(val videoId: String, val title: String)
