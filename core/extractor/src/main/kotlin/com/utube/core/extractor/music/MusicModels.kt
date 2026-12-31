package com.utube.core.extractor.music

import com.utube.core.extractor.model.Thumbnail

/** An artist as credited on a song or album; [id] is null for credits without a page. */
data class ArtistCredit(val id: String?, val name: String)

data class AlbumRef(val id: String, val name: String)

/** Anything YouTube Music shows in a shelf or a result list. */
sealed interface MusicItem {
    val title: String
    val thumbnails: List<Thumbnail>

    data class Song(
        val videoId: String,
        override val title: String,
        val artists: List<ArtistCredit>,
        val album: AlbumRef?,
        val durationSeconds: Int?,
        override val thumbnails: List<Thumbnail>,
        /** A music video (or any non-"art track" upload) rather than an audio track. */
        val isVideo: Boolean = false,
        /** E.g. "1.2B plays", when YouTube shows it. */
        val playsText: String? = null,
    ) : MusicItem

    data class Album(
        val browseId: String,
        override val title: String,
        val artists: List<ArtistCredit>,
        val year: String?,
        override val thumbnails: List<Thumbnail>,
        /** "Album", "Single", "EP"… as shown, localized. */
        val kindText: String?,
    ) : MusicItem

    data class Artist(
        val browseId: String,
        override val title: String,
        /** E.g. "66.3M monthly audience". */
        val subtitle: String?,
        override val thumbnails: List<Thumbnail>,
    ) : MusicItem

    data class Playlist(
        /** `VL…` browse id, or `MPSP…` for a podcast. */
        val browseId: String,
        override val title: String,
        val subtitle: String?,
        override val thumbnails: List<Thumbnail>,
    ) : MusicItem
}

/** Podcast shows are playlists whose id starts like this; an episode has its show for an album. */
const val PODCAST_ID_PREFIX = "MPSP"

val MusicItem.Song.isEpisode: Boolean get() = album?.id?.startsWith(PODCAST_ID_PREFIX) == true

val MusicItem.Song.artistsText: String get() = artists.joinToString(", ") { it.name }

/**
 * The best artwork URL for [size] pixels. YouTube Music's googleusercontent images take their
 * size in the URL (`=w60-h60-…`), so small list thumbnails are re-requested at the size needed.
 */
fun List<Thumbnail>.artworkUrl(size: Int): String? {
    val best = maxByOrNull { it.width }?.url ?: return null
    return SIZED_IMAGE.find(best)?.let { best.replaceRange(it.range, "=w$size-h$size") } ?: best
}

private val SIZED_IMAGE = Regex("""=w\d+-h\d+""")

/** A titled shelf: a carousel on Home or an artist page, a result group in search. */
data class MusicSection(
    val title: String?,
    val items: List<MusicItem>,
    /** Where "More" leads, when the shelf has one. */
    val more: BrowseTarget? = null,
) {
    /** Song-only shelves are drawn as lists (Quick picks, Top songs); the rest as carousels. */
    val isSongList: Boolean get() = items.isNotEmpty() && items.all { it is MusicItem.Song }
}

data class BrowseTarget(val browseId: String, val params: String?)

/** Something to start playing: a song in a playlist or a radio/mix. */
data class WatchTarget(val videoId: String?, val playlistId: String?)

data class MusicHomePage(
    val sections: List<MusicSection>,
    val continuation: String?,
    /** Moods to narrow Home down to ("Workout", "Relax"…), as named by YouTube. */
    val chips: List<MusicChip> = emptyList(),
    /** An account is active but YouTube no longer accepts its sign-in, so these are a visitor's shelves. */
    val isSignInExpired: Boolean = false,
)

/** A mood above Home; [params] asks for its shelves. */
data class MusicChip(val title: String, val params: String)

/** A mood or genre tile; [color] is the ARGB of its stripe. */
data class MusicMood(val title: String, val target: BrowseTarget, val color: Long?)

/** A link to a page of shelves, e.g. "Charts". */
data class MusicLink(val title: String, val target: BrowseTarget)

data class ExplorePage(val links: List<MusicLink>, val sections: List<MusicSection>, val moods: List<MusicMood>)

/** Any page that is just shelves: new releases, charts, a mood, an artist's albums. */
data class ShelvesPage(val title: String?, val sections: List<MusicSection>)

/** A way to steer a radio ("Popular", "Discover", "Party"…). */
data class QueueFilter(val title: String, val playlistId: String, val params: String?, val isSelected: Boolean)

enum class MusicSearchFilter { ALL, SONGS, VIDEOS, ALBUMS, ARTISTS, PLAYLISTS, PODCASTS }

/**
 * Search results. Unfiltered searches come back as several [sections] (top result, songs,
 * albums…) without paging; filtered ones as a single section with a [continuation].
 */
data class MusicSearchPage(val sections: List<MusicSection>, val continuation: String?)

data class MusicSuggestions(val queries: List<String>, val items: List<MusicItem>)

data class AlbumPage(
    val browseId: String,
    val title: String,
    val artists: List<ArtistCredit>,
    val kindText: String?,
    val year: String?,
    /** E.g. "13 songs • 1 hour, 14 minutes". */
    val summary: String?,
    val description: String?,
    val thumbnails: List<Thumbnail>,
    /** `OLAK5uy_…` playlist that plays the album in order. */
    val playlistId: String?,
    val tracks: List<MusicItem.Song>,
    val sections: List<MusicSection>,
)

data class ArtistPage(
    val browseId: String,
    val name: String,
    val description: String?,
    val thumbnails: List<Thumbnail>,
    val subscribersText: String?,
    val audienceText: String?,
    val shuffle: WatchTarget?,
    val radio: WatchTarget?,
    val sections: List<MusicSection>,
)

data class MusicPlaylistPage(
    val browseId: String,
    val title: String,
    val author: String?,
    val subtitle: String?,
    val summary: String?,
    val description: String?,
    val thumbnails: List<Thumbnail>,
    val tracks: List<MusicItem.Song>,
    val continuation: String?,
)

/** A page of what an account keeps: playlists, albums or artists. */
data class LibraryPage(val items: List<MusicItem>, val continuation: String?)

/** A page of tracks, for playlist paging. */
data class TrackPage(val tracks: List<MusicItem.Song>, val continuation: String?)

/** "Up next" for a song or playlist: a finite queue, or an endless radio when [continuation] keeps coming. */
data class QueuePage(
    val tracks: List<MusicItem.Song>,
    val playlistId: String?,
    val continuation: String?,
    /** Browse id of the lyrics tab for the first track. */
    val lyricsBrowseId: String? = null,
    val relatedBrowseId: String? = null,
    /** How this radio can be steered; empty when it can't. */
    val filters: List<QueueFilter> = emptyList(),
)

/** Unsynced lyrics from YouTube Music's lyrics tab; [source] is the licensor's name, e.g. "Musixmatch". */
data class MusicLyrics(val text: String, val source: String?)
