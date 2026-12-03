package com.utube.core.extractor.model

enum class SearchFilter { ALL, VIDEOS, CHANNELS, PLAYLISTS }

sealed interface SearchItem {
    data class Video(val video: VideoSummary) : SearchItem
    data class Channel(val channel: ChannelSummary) : SearchItem
    data class Playlist(val playlist: PlaylistSummary) : SearchItem
}

data class SearchPage(
    val items: List<SearchItem>,
    /** Pass to `searchMore` to load the next page; null when there are no more results. */
    val nextPage: PageToken?,
    /** "Did you mean …" text, if YouTube offered one. */
    val suggestion: String?,
    /** True when YouTube searched for [suggestion] instead of the typed query. */
    val isCorrected: Boolean,
)

/**
 * Opaque continuation handle. Valid only in the process that created it, and only for the call
 * family that returned it. Public so fakes can create one; the payload is internal.
 */
class PageToken(internal val value: Any)
