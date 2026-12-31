package com.utube.core.extractor.music

import com.utube.core.extractor.model.Thumbnail
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Turns YouTube Music (`WEB_REMIX`) InnerTube responses into [MusicItem]s and pages.
 *
 * Item kinds come from navigation endpoints (a `watchEndpoint` is a song, a `browseEndpoint`'s
 * page type says album, artist or playlist), never from display text, so parsing works in any
 * interface language.
 */
internal object MusicParser {

    // ---- Pages -------------------------------------------------------------------------------

    fun home(json: JsonElement): MusicHomePage {
        val list = json.path("contents", "singleColumnBrowseResultsRenderer", "tabs", 0, "tabRenderer", "content", "sectionListRenderer")
        val chips = list.path("header", "chipCloudRenderer", "chips").list.mapNotNull { chip ->
            val renderer = chip["chipCloudChipRenderer"]
            MusicChip(
                title = renderer["text"].text() ?: return@mapNotNull null,
                params = renderer["navigationEndpoint"].browse()?.params ?: return@mapNotNull null,
            )
        }
        return MusicHomePage(list["contents"].list.mapNotNull(::section), list.continuation(), chips)
    }

    fun explore(json: JsonElement): ExplorePage {
        val contents = json.path("contents", "singleColumnBrowseResultsRenderer", "tabs", 0, "tabRenderer", "content", "sectionListRenderer", "contents").list
        val buttons = contents.flatMap { it.path("gridRenderer", "items").list + it.path("musicCarouselShelfRenderer", "contents").list }
            .mapNotNull { it["musicNavigationButtonRenderer"] }
        val moods = buttons.mapNotNull { button ->
            val target = button["clickCommand"].browse()?.target()?.takeIf { it.browseId == MOOD_PAGE } ?: return@mapNotNull null
            MusicMood(
                title = button["buttonText"].text() ?: return@mapNotNull null,
                target = target,
                color = (button.path("solid", "leftStripeColor") as? JsonPrimitive)?.longOrNull,
            )
        }
        val links = buttons.mapNotNull { button ->
            val target = button["clickCommand"].browse()?.target()?.takeIf { it.browseId in EXPLORE_LINKS } ?: return@mapNotNull null
            MusicLink(button["buttonText"].text() ?: return@mapNotNull null, target)
        }
        return ExplorePage(links, contents.mapNotNull(::section), moods.distinct())
    }

    fun shelves(json: JsonElement): ShelvesPage {
        val header = json["header"].renderer()?.second
        val contents = json.path("contents", "singleColumnBrowseResultsRenderer", "tabs", 0, "tabRenderer", "content", "sectionListRenderer", "contents").list
        return ShelvesPage(header["title"].text(), contents.mapNotNull(::section))
    }

    fun homeContinuation(json: JsonElement): MusicHomePage {
        val list = json.path("continuationContents", "sectionListContinuation")
        return MusicHomePage(list["contents"].list.mapNotNull(::section), list.continuation())
    }

    /** One of the account's library pages: a grid or a list, sometimes wrapped in a section of its own. */
    fun library(json: JsonElement): LibraryPage {
        val contents = json.path("contents", "singleColumnBrowseResultsRenderer", "tabs", 0, "tabRenderer", "content", "sectionListRenderer", "contents").list
        val shelf = (contents.flatMap { it.path("itemSectionRenderer", "contents").list } + contents)
            .firstNotNullOfOrNull { it["gridRenderer"] ?: it["musicShelfRenderer"] }
        return libraryPage(shelf)
    }

    fun libraryContinuation(json: JsonElement): LibraryPage =
        libraryPage(json.path("continuationContents", "gridContinuation") ?: json.path("continuationContents", "musicShelfContinuation"))

    /** "New playlist" is a tile there too; it leads nowhere and is left out like anything else unknown. */
    private fun libraryPage(shelf: JsonElement?) =
        LibraryPage((shelf["items"].list + shelf["contents"].list).mapNotNull(::item).filter { it !is MusicItem.Song }, shelf.continuation())

    fun search(json: JsonElement, filtered: Boolean): MusicSearchPage {
        val list = json.path("contents", "tabbedSearchResultsRenderer", "tabs", 0, "tabRenderer", "content", "sectionListRenderer")
        val contents = list["contents"].list
        val continuation = if (filtered) contents.firstNotNullOfOrNull { it["musicShelfRenderer"]?.continuation() } else null
        return MusicSearchPage(contents.mapNotNull(::section), continuation)
    }

    fun searchContinuation(json: JsonElement): MusicSearchPage {
        val shelf = json.path("continuationContents", "musicShelfContinuation")
        return MusicSearchPage(listOf(MusicSection(null, shelf["contents"].list.mapNotNull(::item))), shelf.continuation())
    }

    fun suggestions(json: JsonElement): MusicSuggestions {
        val queries = mutableListOf<String>()
        val items = mutableListOf<MusicItem>()
        json["contents"].list.forEach { section ->
            section.path("searchSuggestionsSectionRenderer", "contents").list.forEach { entry ->
                // Signed in, searches made before come as a renderer of their own.
                val suggestion = entry["searchSuggestionRenderer"] ?: entry["historySuggestionRenderer"]
                if (suggestion != null) {
                    (suggestion.path("navigationEndpoint", "searchEndpoint", "query").string ?: suggestion["suggestion"].text())
                        ?.let(queries::add)
                } else {
                    item(entry)?.let(items::add)
                }
            }
        }
        return MusicSuggestions(queries, items)
    }

    fun album(json: JsonElement, browseId: String): AlbumPage {
        val header = json.path("contents", "twoColumnBrowseResultsRenderer", "tabs", 0, "tabRenderer", "content", "sectionListRenderer", "contents", 0, "musicResponsiveHeaderRenderer")
            ?: throw IllegalStateException("No album header")
        val title = header["title"].text() ?: throw IllegalStateException("Album without a title")
        val subtitle = header["subtitle"].runs()
        val artists = artists(header["straplineTextOne"].runs())
        val thumbnails = header["thumbnail"].anyThumbnails()
        val ref = AlbumRef(browseId, title)

        val shelves = json.path("contents", "twoColumnBrowseResultsRenderer", "secondaryContents", "sectionListRenderer", "contents").list
        val trackShelf = shelves.firstNotNullOfOrNull { it["musicShelfRenderer"] }
        val tracks = trackShelf["contents"].list.mapNotNull(::item).filterIsInstance<MusicItem.Song>().map { song ->
            song.copy(
                album = song.album ?: ref,
                artists = song.artists.ifEmpty { artists },
                thumbnails = song.thumbnails.ifEmpty { thumbnails },
            )
        }
        val playlistId = trackShelf["contents"].list.firstNotNullOfOrNull { row ->
            row.path("musicResponsiveListItemRenderer", "flexColumns", 0, "musicResponsiveListItemFlexColumnRenderer", "text", "runs", 0, "navigationEndpoint")
                .watch()?.playlistId
        }
        return AlbumPage(
            browseId = browseId,
            title = title,
            artists = artists,
            kindText = segments(subtitle).firstOrNull()?.takeIf { s -> s.none { it.hasNavigation } }?.joinText()?.takeUnless { YEAR.matches(it) },
            year = subtitle.mapNotNull { it["text"].string }.firstOrNull { YEAR.matches(it) },
            summary = header["secondSubtitle"].text(),
            description = header.path("description", "musicDescriptionShelfRenderer", "description").text(),
            thumbnails = thumbnails,
            playlistId = playlistId,
            tracks = tracks,
            sections = shelves.filter { it["musicShelfRenderer"] == null }.mapNotNull(::section),
        )
    }

    fun artist(json: JsonElement, browseId: String): ArtistPage {
        val header = json["header"].renderer()?.second ?: throw IllegalStateException("No artist header")
        return ArtistPage(
            browseId = browseId,
            name = header["title"].text() ?: throw IllegalStateException("Artist without a name"),
            description = header["description"].text(),
            thumbnails = header["thumbnail"].anyThumbnails().ifEmpty { header["foregroundThumbnail"].anyThumbnails() },
            subscribersText = header.path("subscriptionButton", "subscribeButtonRenderer", "subscriberCountText").text(),
            audienceText = header["monthlyListenerCount"].text(),
            shuffle = header.path("playButton", "buttonRenderer", "navigationEndpoint").watch()?.target(),
            radio = header.path("startRadioButton", "buttonRenderer", "navigationEndpoint").watch()?.target(),
            sections = json.path("contents", "singleColumnBrowseResultsRenderer", "tabs", 0, "tabRenderer", "content", "sectionListRenderer", "contents")
                .list.mapNotNull(::section),
        )
    }

    fun playlist(json: JsonElement, browseId: String): MusicPlaylistPage {
        val header = json.path("contents", "twoColumnBrowseResultsRenderer", "tabs", 0, "tabRenderer", "content", "sectionListRenderer", "contents", 0, "musicResponsiveHeaderRenderer")
            ?: json.path("contents", "twoColumnBrowseResultsRenderer", "tabs", 0, "tabRenderer", "content", "sectionListRenderer", "contents", 0, "musicEditablePlaylistDetailHeaderRenderer", "header", "musicResponsiveHeaderRenderer")
            ?: json.path("header", "musicDetailHeaderRenderer")
            ?: throw IllegalStateException("No playlist header")
        val shelf = json.path("contents", "twoColumnBrowseResultsRenderer", "secondaryContents", "sectionListRenderer", "contents")
            .list.firstNotNullOfOrNull { it["musicPlaylistShelfRenderer"] }
        return MusicPlaylistPage(
            browseId = browseId,
            title = header["title"].text() ?: throw IllegalStateException("Playlist without a title"),
            author = header["straplineTextOne"].text(),
            subtitle = header["subtitle"].text(),
            summary = header["secondSubtitle"].text(),
            description = header.path("description", "musicDescriptionShelfRenderer", "description").text(),
            thumbnails = header["thumbnail"].anyThumbnails(),
            tracks = shelf["contents"].list.mapNotNull(::item).filterIsInstance<MusicItem.Song>(),
            continuation = shelf.continuation(),
        )
    }

    /** A podcast show (`MPSP…`): a playlist of episodes, newest first. */
    fun podcast(json: JsonElement, browseId: String): MusicPlaylistPage {
        val columns = json.path("contents", "twoColumnBrowseResultsRenderer")
        val header = columns.path("tabs", 0, "tabRenderer", "content", "sectionListRenderer", "contents", 0, "musicResponsiveHeaderRenderer")
            ?: throw IllegalStateException("No podcast header")
        val shelf = columns.path("secondaryContents", "sectionListRenderer", "contents").list.firstNotNullOfOrNull { it["musicShelfRenderer"] }
        val title = header["title"].text() ?: throw IllegalStateException("Podcast without a title")
        val show = AlbumRef(browseId, title)
        return MusicPlaylistPage(
            browseId = browseId,
            title = title,
            author = header["straplineTextOne"].text(),
            subtitle = header["subtitle"].text(),
            summary = header["secondSubtitle"].text(),
            description = header.path("description", "musicDescriptionShelfRenderer", "description").text(),
            thumbnails = header["thumbnail"].anyThumbnails(),
            tracks = shelf["contents"].list.mapNotNull(::item).filterIsInstance<MusicItem.Song>().map { it.ofShow(show) },
            continuation = shelf.continuation(),
        )
    }

    fun podcastContinuation(json: JsonElement, show: AlbumRef): TrackPage {
        val shelf = json.path("continuationContents", "musicShelfContinuation")
        return TrackPage(
            tracks = shelf["contents"].list.mapNotNull(::item).filterIsInstance<MusicItem.Song>().map { it.ofShow(show) },
            continuation = shelf.continuation(),
        )
    }

    /** On a show's own page the episodes don't name it. */
    private fun MusicItem.Song.ofShow(show: AlbumRef) =
        copy(album = album ?: show, artists = artists.ifEmpty { listOf(ArtistCredit(null, show.name)) })

    /** The Related tab (`MPTR…`): shelves of songs, playlists and artists close to one song. */
    fun related(json: JsonElement): List<MusicSection> = json.path("contents", "sectionListRenderer", "contents").list.mapNotNull(::section)

    fun playlistContinuation(json: JsonElement): TrackPage {
        val shelf = json.path("continuationContents", "musicPlaylistShelfContinuation")
        val appended = json["onResponseReceivedActions"].list
            .flatMap { it.path("appendContinuationItemsAction", "continuationItems").list }
        val contents = shelf["contents"].list + appended
        return TrackPage(
            tracks = contents.mapNotNull(::item).filterIsInstance<MusicItem.Song>(),
            continuation = shelf.continuation() ?: contents.lastContinuationToken(),
        )
    }

    fun queue(json: JsonElement): QueuePage {
        val tabs = json.path("contents", "singleColumnMusicWatchNextResultsRenderer", "tabbedRenderer", "watchNextTabbedResultsRenderer", "tabs").list
        val panel = tabs.firstOrNull().path("tabRenderer", "content", "musicQueueRenderer", "content", "playlistPanelRenderer")
        fun tabPage(type: String) = tabs.firstNotNullOfOrNull { tab ->
            tab.path("tabRenderer", "endpoint").browse()?.takeIf { it.pageType == type }?.id
        }
        val chips = tabs.firstOrNull().path("tabRenderer", "content", "musicQueueRenderer", "subHeaderChipCloud", "chipCloudRenderer", "chips")
        return panelPage(panel).copy(lyricsBrowseId = tabPage(PAGE_LYRICS), relatedBrowseId = tabPage(PAGE_RELATED), filters = chips.list.mapNotNull(::queueFilter))
    }

    fun queueContinuation(json: JsonElement): QueuePage = panelPage(json.path("continuationContents", "playlistPanelContinuation"))

    /** Songs looked up by their ids (`music/get_queue`). */
    fun songs(json: JsonElement): List<MusicItem.Song> =
        json["queueDatas"].list.mapNotNull { it["content"]?.let(::item) }.filterIsInstance<MusicItem.Song>()

    /** The lyrics tab (`MPLY…` browse id): plain text and its credit, or null when there are none. */
    fun lyrics(json: JsonElement): MusicLyrics? {
        val shelf = json.path("contents", "sectionListRenderer", "contents").list
            .firstNotNullOfOrNull { it["musicDescriptionShelfRenderer"] } ?: return null
        val text = shelf["description"].runs().joinToString("") { it["text"].string.orEmpty() }.trim()
        if (text.isEmpty()) return null
        val source = shelf["footer"].text()?.removePrefix("Source:")?.trim()?.ifEmpty { null }
        return MusicLyrics(text, source)
    }

    /**
     * How loud a song is against YouTube's reference level, in dB (positive: louder), from a
     * `player` response's `playerConfig.audioConfig`; null when it isn't given.
     */
    fun loudnessDb(json: JsonElement): Double? =
        (json.path("playerConfig", "audioConfig", "loudnessDb") as? JsonPrimitive)?.doubleOrNull

    private fun queueFilter(chip: JsonElement): QueueFilter? {
        val renderer = chip["chipCloudChipRenderer"]
        val watch = renderer.path("navigationEndpoint", "queueUpdateCommand", "fetchContentsCommand", "watchEndpoint")
        return QueueFilter(
            title = renderer["text"].text() ?: return null,
            playlistId = watch["playlistId"].string ?: return null,
            params = watch["params"].string,
            isSelected = (renderer["isSelected"] as? JsonPrimitive)?.booleanOrNull ?: false,
        )
    }

    private fun panelPage(panel: JsonElement?) = QueuePage(
        tracks = panel["contents"].list.mapNotNull(::item).filterIsInstance<MusicItem.Song>(),
        playlistId = panel["playlistId"].string,
        continuation = panel.continuation(),
    )

    // ---- Sections ----------------------------------------------------------------------------

    fun section(element: JsonElement): MusicSection? {
        val (name, shelf) = element.renderer() ?: return null
        val section = when (name) {
            "musicCarouselShelfRenderer" -> {
                val header = shelf.path("header", "musicCarouselShelfBasicHeaderRenderer")
                MusicSection(
                    title = header["title"].text(),
                    items = shelf["contents"].list.mapNotNull(::item),
                    more = header.path("moreContentButton", "buttonRenderer", "navigationEndpoint").browse()?.target()
                        ?: header["title"].runs().firstOrNull()?.get("navigationEndpoint").browse()?.target(),
                )
            }
            "musicShelfRenderer" -> MusicSection(
                title = shelf["title"].text(),
                items = shelf["contents"].list.mapNotNull(::item),
                more = shelf["title"].runs().firstOrNull()?.get("navigationEndpoint").browse()?.target(),
            )
            "musicCardShelfRenderer" -> MusicSection(
                title = shelf.path("header", "musicCardShelfHeaderBasicRenderer", "title").text(),
                items = listOfNotNull(cardItem(shelf)) + shelf["contents"].list.mapNotNull(::item),
            )
            "gridRenderer" -> MusicSection(
                title = shelf.path("header", "gridHeaderRenderer", "title").text(),
                items = shelf["items"].list.mapNotNull(::item),
            )
            "musicPlaylistShelfRenderer" -> MusicSection(null, shelf["contents"].list.mapNotNull(::item))
            else -> null
        }
        return section?.takeIf { it.items.isNotEmpty() }
    }

    // ---- Items -------------------------------------------------------------------------------

    fun item(element: JsonElement): MusicItem? {
        val (name, renderer) = element.renderer() ?: return null
        return when (name) {
            "musicResponsiveListItemRenderer" -> responsiveItem(renderer)
            "musicTwoRowItemRenderer" -> twoRowItem(renderer)
            "musicMultiRowListItemRenderer" -> episode(renderer)
            "playlistPanelVideoRenderer" -> panelSong(renderer)
            "playlistPanelVideoWrapperRenderer" -> renderer["primaryRenderer"]?.let(::item)
            else -> null
        }
    }

    /** A row: search results, album and playlist tracks, Quick picks. */
    private fun responsiveItem(row: JsonElement): MusicItem? {
        val columns = row["flexColumns"].list.map { it.path("musicResponsiveListItemFlexColumnRenderer", "text") }
        val titleRun = columns.firstOrNull().runs().firstOrNull()
        val title = columns.firstOrNull().text() ?: return null
        val details = columns.drop(1).flatMap { it.runs() }
        val thumbnails = row["thumbnail"].anyThumbnails()

        val watch = titleRun?.get("navigationEndpoint").watch() ?: row["navigationEndpoint"].watch()
        val videoId = row.path("playlistItemData", "videoId").string ?: watch?.videoId
        if (videoId != null) {
            val fixed = row["fixedColumns"].list.firstNotNullOfOrNull { it.path("musicResponsiveListItemFixedColumnRenderer", "text").text() }
            val plays = columns.drop(2)
                .filter { column -> column.runs().none { it.hasNavigation } }
                .mapNotNull { it.text() }
                .firstOrNull { parseDuration(it) == null }
            return MusicItem.Song(
                videoId = videoId,
                title = title,
                artists = artists(details),
                album = album(details),
                durationSeconds = fixed?.let(::parseDuration) ?: duration(details),
                thumbnails = thumbnails,
                isVideo = watch?.isVideo ?: false,
                playsText = plays,
            )
        }
        val browse = row["navigationEndpoint"].browse() ?: titleRun?.get("navigationEndpoint").browse() ?: return null
        return browseItem(browse, title, details, thumbnails)
    }

    /** A tile: Home carousels, artist page shelves. */
    private fun twoRowItem(tile: JsonElement): MusicItem? {
        val title = tile["title"].text() ?: return null
        val subtitle = tile["subtitle"].runs()
        val thumbnails = tile["thumbnailRenderer"].anyThumbnails()
        val endpoint = tile["navigationEndpoint"]
        endpoint.watch()?.let { watch ->
            val videoId = watch.videoId ?: return null
            return MusicItem.Song(videoId, title, artists(subtitle), album(subtitle), duration(subtitle), thumbnails, watch.isVideo)
        }
        val browse = endpoint.browse() ?: tile["title"].runs().firstOrNull()?.get("navigationEndpoint").browse() ?: return null
        return browseItem(browse, title, subtitle, thumbnails)
    }

    /** The "Top result" card in unfiltered search. */
    private fun cardItem(card: JsonElement): MusicItem? {
        val titleRun = card["title"].runs().firstOrNull() ?: return null
        val title = card["title"].text() ?: return null
        val subtitle = card["subtitle"].runs()
        val thumbnails = card["thumbnail"].anyThumbnails()
        val endpoint = titleRun["navigationEndpoint"] ?: card["onTap"]
        endpoint.watch()?.let { watch ->
            val videoId = watch.videoId ?: return null
            return MusicItem.Song(videoId, title, artists(subtitle), album(subtitle), duration(subtitle), thumbnails, watch.isVideo)
        }
        return endpoint.browse()?.let { browseItem(it, title, subtitle, thumbnails) }
    }

    /** A podcast episode, which plays like a song. */
    private fun episode(row: JsonElement): MusicItem.Song? {
        return MusicItem.Song(
            videoId = row["onTap"].watch()?.videoId ?: return null,
            title = row["title"].text() ?: return null,
            artists = row["secondTitle"].text()?.let { listOf(ArtistCredit(null, it)) }.orEmpty(),
            album = album(row["secondTitle"].runs()),
            durationSeconds = null,
            thumbnails = row["thumbnail"].anyThumbnails(),
            isVideo = true,
            // "19 min • 607K views • 4h ago"
            playsText = listOfNotNull(
                row.path("playbackProgress", "musicPlaybackProgressRenderer", "playbackProgressText").text()?.trim(' ', '•'),
                row["subtitle"].text(),
            ).filter { it.isNotBlank() }.joinToString(" • ").ifEmpty { null },
        )
    }

    /** A queue entry from `/next`. */
    private fun panelSong(entry: JsonElement): MusicItem.Song? {
        val watch = entry["navigationEndpoint"].watch()
        val videoId = entry["videoId"].string ?: watch?.videoId ?: return null
        val byline = entry["longBylineText"].runs().ifEmpty { entry["shortBylineText"].runs() }
        return MusicItem.Song(
            videoId = videoId,
            title = entry["title"].text() ?: return null,
            artists = artists(byline),
            album = album(byline),
            durationSeconds = entry["lengthText"].text()?.let(::parseDuration),
            thumbnails = entry["thumbnail"].anyThumbnails(),
            isVideo = watch?.isVideo ?: false,
        )
    }

    private fun browseItem(browse: Browse, title: String, details: List<JsonElement>, thumbnails: List<Thumbnail>): MusicItem? =
        when (browse.pageType) {
            // In the library an artist's page is the account's own; without the prefix it's everyone's.
            PAGE_ARTIST, PAGE_USER_CHANNEL, PAGE_LIBRARY_ARTIST -> MusicItem.Artist(browse.id.removePrefix("MPLA"), title, subtitle(details), thumbnails)
            PAGE_ALBUM -> MusicItem.Album(
                browseId = browse.id,
                title = title,
                artists = artists(details),
                year = details.mapNotNull { it["text"].string }.lastOrNull { YEAR.matches(it) },
                thumbnails = thumbnails,
                kindText = segments(details).firstOrNull()
                    ?.takeIf { s -> s.none { it.hasNavigation } }
                    ?.joinText()
                    ?.takeUnless { YEAR.matches(it) },
            )
            PAGE_PLAYLIST, PAGE_PODCAST -> MusicItem.Playlist(browse.id, title, subtitle(details), thumbnails)
            else -> null
        }

    // ---- Runs --------------------------------------------------------------------------------

    /**
     * Credited artists: runs linking to artist pages, or, for credits without pages, the first
     * plain segment ("Song • Artist • 3:15" → the segment after a type label is skipped).
     */
    fun artists(runs: List<JsonElement>): List<ArtistCredit> {
        val linked = runs.mapNotNull { run ->
            val browse = run["navigationEndpoint"].browse() ?: return@mapNotNull null
            if (browse.pageType != PAGE_ARTIST && browse.pageType != PAGE_USER_CHANNEL) return@mapNotNull null
            ArtistCredit(browse.id, run["text"].string ?: return@mapNotNull null)
        }
        if (linked.isNotEmpty()) return linked
        val plain = segments(runs)
            .filter { s -> s.none { it.hasNavigation } }
            .map { it.joinText() }
            .firstOrNull { text -> text !in TYPE_LABELS && parseDuration(text) == null && !YEAR.matches(text) && !text.any(Char::isDigit) }
        return plain?.let { listOf(ArtistCredit(null, it)) }.orEmpty()
    }

    /** The album of a song, or the show of an episode. */
    private fun album(runs: List<JsonElement>): AlbumRef? = runs.firstNotNullOfOrNull { run ->
        val browse = run["navigationEndpoint"].browse()?.takeIf { it.pageType == PAGE_ALBUM || it.pageType == PAGE_PODCAST } ?: return@firstNotNullOfOrNull null
        AlbumRef(browse.id, run["text"].string ?: return@firstNotNullOfOrNull null)
    }

    private fun duration(runs: List<JsonElement>): Int? =
        runs.firstNotNullOfOrNull { run -> run["text"].string?.let(::parseDuration) }

    /** Detail text without the leading type label: "Artist • 66M monthly audience" → "66M monthly audience". */
    private fun subtitle(runs: List<JsonElement>): String? {
        val parts = segments(runs).map { it.joinText() }.filter { it.isNotBlank() }
        val shown = if (parts.size > 1 && parts.first() in TYPE_LABELS) parts.drop(1) else parts
        return shown.joinToString(" • ").ifBlank { null }
    }

    /** Splits runs at the " • " separators YouTube Music puts between fields. */
    private fun segments(runs: List<JsonElement>): List<List<JsonElement>> {
        val result = mutableListOf<MutableList<JsonElement>>(mutableListOf())
        runs.forEach { run ->
            if (run["text"].string?.trim() == "•") result += mutableListOf<JsonElement>() else result.last() += run
        }
        return result.filter { it.isNotEmpty() }
    }

    private fun List<JsonElement>.joinText() = joinToString("") { it["text"].string.orEmpty() }.trim()

    private val JsonElement.hasNavigation: Boolean get() = this["navigationEndpoint"] != null

    // ---- Endpoints ---------------------------------------------------------------------------

    private data class Browse(val id: String, val params: String?, val pageType: String?) {
        fun target() = BrowseTarget(id, params)
    }

    private data class Watch(val videoId: String?, val playlistId: String?, val musicVideoType: String?) {
        /** Anything but an "art track" (ATV) is a video: official videos, user uploads. */
        val isVideo: Boolean get() = musicVideoType != null && musicVideoType != "MUSIC_VIDEO_TYPE_ATV"
        fun target() = WatchTarget(videoId, playlistId)
    }

    private fun JsonElement?.browse(): Browse? {
        val endpoint = this["browseEndpoint"] ?: return null
        return Browse(
            id = endpoint["browseId"].string ?: return null,
            params = endpoint["params"].string,
            pageType = endpoint.path("browseEndpointContextSupportedConfigs", "browseEndpointContextMusicConfig", "pageType").string,
        )
    }

    private fun JsonElement?.watch(): Watch? {
        this["watchEndpoint"]?.let { endpoint ->
            return Watch(
                videoId = endpoint["videoId"].string,
                playlistId = endpoint["playlistId"].string,
                musicVideoType = endpoint.path("watchEndpointMusicSupportedConfigs", "watchEndpointMusicConfig", "musicVideoType").string,
            )
        }
        return this["watchPlaylistEndpoint"]?.let { Watch(null, it["playlistId"].string ?: return null, null) }
    }

    /** Next-page token in the classic `continuations` list, or a trailing `continuationItemRenderer`. */
    private fun JsonElement?.continuation(): String? =
        this["continuations"].list.firstNotNullOfOrNull {
            it.path("nextContinuationData", "continuation").string ?: it.path("nextRadioContinuationData", "continuation").string
        } ?: this["contents"].list.lastContinuationToken()

    private fun List<JsonElement>.lastContinuationToken(): String? =
        lastOrNull().path("continuationItemRenderer", "continuationEndpoint", "continuationCommand", "token").string

    /** "5:38" → 338, "1:02:03" → 3723. */
    fun parseDuration(text: String): Int? {
        if (!DURATION.matches(text.trim())) return null
        return text.trim().split(':').fold(0) { total, part -> total * 60 + part.toInt() }
    }

    private val DURATION = Regex("""\d{1,2}(:\d{2}){1,2}""")
    private val YEAR = Regex("""\d{4}""")

    /** English type labels; only used to tidy subtitles, never to decide an item's kind. */
    private val TYPE_LABELS = setOf("Song", "Video", "Album", "Single", "EP", "Artist", "Playlist", "Episode", "Podcast", "Profile")

    private const val MOOD_PAGE = "FEmusic_moods_and_genres_category"
    private val EXPLORE_LINKS = setOf("FEmusic_new_releases", "FEmusic_charts")
    private const val PAGE_ARTIST = "MUSIC_PAGE_TYPE_ARTIST"
    private const val PAGE_LIBRARY_ARTIST = "MUSIC_PAGE_TYPE_LIBRARY_ARTIST"
    private const val PAGE_USER_CHANNEL = "MUSIC_PAGE_TYPE_USER_CHANNEL"
    private const val PAGE_ALBUM = "MUSIC_PAGE_TYPE_ALBUM"
    private const val PAGE_PLAYLIST = "MUSIC_PAGE_TYPE_PLAYLIST"
    private const val PAGE_PODCAST = "MUSIC_PAGE_TYPE_PODCAST_SHOW_DETAIL_PAGE"
    private const val PAGE_LYRICS = "MUSIC_PAGE_TYPE_TRACK_LYRICS"
    private const val PAGE_RELATED = "MUSIC_PAGE_TYPE_TRACK_RELATED"
}
