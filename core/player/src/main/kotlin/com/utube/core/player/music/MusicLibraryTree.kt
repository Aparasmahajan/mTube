package com.utube.core.player.music

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import androidx.annotation.DrawableRes
import androidx.annotation.OptIn
import androidx.annotation.StringRes
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.utube.core.data.repository.MusicLibraryRepository
import com.utube.core.data.repository.MusicPicksRepository
import com.utube.core.data.repository.UserPreferencesRepository
import com.utube.core.extractor.music.BrowseTarget
import com.utube.core.extractor.music.MusicExtractor
import com.utube.core.extractor.music.MusicItem
import com.utube.core.extractor.music.MusicSearchFilter
import com.utube.core.extractor.music.MusicSection
import com.utube.core.extractor.music.artworkUrl
import com.utube.core.player.R
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * What Android Auto (and other media browsers) show of the music app, in YouTube Music's four tabs: Home
 * and Explore with their shelves under headings, the library, and the songs saved on the phone. Home starts
 * with what plays at one touch. The car draws it all; from here come the order, headings and kinds of rows. Plus
 * search, voice requests, and going on with the last queue.
 *
 * Choosing a song plays the list it's in from there; a search result or a voice request starts its
 * radio, as in the app. Main thread only.
 */
@OptIn(UnstableApi::class)
@Singleton
internal class MusicLibraryTree @Inject constructor(
    @ApplicationContext private val context: Context,
    private val music: MusicExtractor,
    private val offline: OfflineAudio,
    private val library: MusicLibraryRepository,
    private val picks: MusicPicksRepository,
    private val radios: RadioQueues,
    private val buttons: MusicSessionButtons,
    private val preferences: UserPreferencesRepository,
) : MediaLibrarySession.Callback {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Time in ms; tests set it. */
    internal var clock: () -> Long = System::currentTimeMillis

    private class Kept<T>(val value: T, val at: Long)

    private class Recent<T> : LinkedHashMap<String, Kept<T>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Kept<T>>) = size > MAX_KEPT
    }

    /** Lists by id, as last loaded: browsing pages through them, playing queues from them. */
    private val lists = Recent<List<Entry>>()

    /** The shelves of the pages that have some. */
    private val shelves = Recent<List<MusicSection>>()

    private sealed interface Entry {
        /** The heading it's shown under. */
        val group: String?

        data class Folder(
            val id: String,
            val title: String,
            val subtitle: String? = null,
            val artwork: Uri? = null,
            val mediaType: Int = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
            override val group: String? = null,
            /** How what's inside is shown; null leaves it to the car. */
            val songsAsGrid: Boolean? = null,
            /** One of [MediaConstants]' EXTRAS_VALUE_CONTENT_STYLE_…, where it isn't shown like the others around it. */
            val style: Int? = null,
        ) : Entry

        /** [listId] is what's queued when it's chosen. */
        data class Song(val track: MusicTrack, val listId: String, override val group: String? = null) : Entry

        /** Plays a whole list at one touch: [id] is the list's and [ANY] or [ALL], or [RESUME]. */
        data class Play(
            val id: String,
            val title: String,
            val artwork: Uri?,
            val subtitle: String? = null,
            override val group: String? = null,
            val style: Int? = null,
        ) : Entry
    }

    /** Folders that show something else from now on, for a car that has them open. */
    val changed: Flow<String> = preferences.preferences.map { it.playlistsOnly }.distinctUntilChanged().drop(1).map { LIBRARY }

    // ---- The session ------------------------------------------------------------------------

    override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
        MediaSession.ConnectionResult.AcceptedResultBuilder(session)
            .setAvailableSessionCommands(
                MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                    .apply { MusicSessionButtons.COMMANDS.forEach(::add) }
                    .build(),
            )
            .build()

    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle,
    ): ListenableFuture<SessionResult> = future {
        SessionResult(if (buttons.press(customCommand.customAction)) SessionResult.RESULT_SUCCESS else SessionError.ERROR_NOT_SUPPORTED)
    }

    /** Play pressed on headphones, in the car or in the system's media controls while nothing is loaded. */
    override fun onPlaybackResumption(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): ListenableFuture<MediaItemsWithStartPosition> = future { lastQueue() ?: throw IllegalStateException("Nothing to go on with") }

    // ---- Browsing ---------------------------------------------------------------------------

    override fun onGetLibraryRoot(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> {
        val styles = Bundle().apply {
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM)
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
        }
        return Futures.immediateFuture(LibraryResult.ofItem(folder(Entry.Folder(ROOT, "")), LibraryParams.Builder().setExtras(styles).build()))
    }

    override fun onGetChildren(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = libraryFuture {
        LibraryResult.ofItemList(children(parentId).page(page, pageSize), params)
    }

    override fun onGetItem(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> {
        val item = lists.values.asSequence().flatMap { it.value }.map { it.toMediaItem(emptySet()) }.firstOrNull { it.mediaId == mediaId }
        return Futures.immediateFuture(item?.let { LibraryResult.ofItem(it, null) } ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))
    }

    override fun onSearch(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<Void>> {
        scope.launch {
            val count = try {
                load(SEARCH + query).size
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                0
            }
            session.notifySearchResultChanged(browser, query, count, params)
        }
        return Futures.immediateFuture(LibraryResult.ofVoid())
    }

    override fun onGetSearchResult(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = libraryFuture {
        LibraryResult.ofItemList(children(SEARCH + query).page(page, pageSize), params)
    }

    /** What's in the folder [parentId], as a browser gets it. */
    internal suspend fun children(parentId: String): List<MediaItem> {
        val saved = offline.songs()
        val shortcuts = if (parentId == HOME) shortcuts(saved.size) else emptyList()
        val entries = try {
            load(parentId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            shortcuts.ifEmpty { throw e }
            emptyList()
        }
        val savedIds = saved.mapTo(HashSet()) { it.videoId }
        return (shortcuts + entries).map { it.toMediaItem(savedIds) }
    }

    // ---- Playing ----------------------------------------------------------------------------

    /** Something chosen in the car, or a voice request ("play … on uTube Music"), becomes a queue. */
    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaItemsWithStartPosition> = future {
        queue(mediaItems, startIndex, startPositionMs) { mediaSession.player.shuffleModeEnabled = true }
    }

    internal suspend fun queue(
        mediaItems: List<MediaItem>,
        startIndex: Int = 0,
        startPositionMs: Long = 0,
        turnOnShuffle: () -> Unit,
    ): MediaItemsWithStartPosition {
        val single = mediaItems.singleOrNull()
            ?: return start(mediaItems.map { track(it, it.mediaId.split().second) }, startIndex, startPositionMs)
        if (single.mediaId.isEmpty()) {
            return spoken(single.requestMetadata.searchQuery.orEmpty(), single.requestMetadata.extras ?: Bundle.EMPTY)
        }
        if (single.mediaId == RESUME) return checkNotNull(lastQueue()) { "Nothing to go on with" }
        val (listId, videoId) = single.mediaId.split()
        val songs = listId?.let { songs(it) }.orEmpty()
        if (videoId == ANY) {
            check(songs.isNotEmpty()) { "Nothing to shuffle" }
            turnOnShuffle()
            return start(songs, songs.indices.random())
        }
        if (videoId == ALL) {
            check(songs.isNotEmpty()) { "Nothing to play" }
            return start(songs)
        }
        val index = songs.indexOfFirst { it.videoId == videoId }
        if (songs.size > 1 && index >= 0 && listId?.startsWith(SEARCH) != true) return start(songs, index, startPositionMs)
        return radio(songs.getOrNull(index) ?: track(single, videoId), startPositionMs)
    }

    /** "Add to queue" from a browser: the items as the player wants them. */
    override fun onAddMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
    ): ListenableFuture<MutableList<MediaItem>> = Futures.immediateFuture(
        mediaItems.map { item -> track(item, item.mediaId.split().second).toMediaItem() }.toMutableList(),
    )

    /**
     * "Play some jazz", "play the album Discovery": the assistant says in [extras] when it knows what kind
     * of thing was asked for. Just "play music" goes on with the last queue, or finds something to start with.
     */
    private suspend fun spoken(query: String, extras: Bundle): MediaItemsWithStartPosition {
        if (query.isBlank()) {
            lastQueue()?.let { return it }
            val songs = load(LIKED).songs().ifEmpty { load(DOWNLOADS).songs() }
            if (songs.isNotEmpty()) return start(songs, songs.indices.random())
            return radio(load(HOME).songs().firstOrNull() ?: throw IllegalStateException("Nothing to play"))
        }
        val results = sections(SEARCH + query).flatMap { it.items }
        val page = when (extras.getString(MediaStore.EXTRA_MEDIA_FOCUS)) {
            MediaStore.Audio.Artists.ENTRY_CONTENT_TYPE -> results.firstOrNull { it is MusicItem.Artist }
            MediaStore.Audio.Albums.ENTRY_CONTENT_TYPE -> results.firstOrNull { it is MusicItem.Album }
            PLAYLIST_FOCUS, MediaStore.Audio.Genres.ENTRY_CONTENT_TYPE -> results.firstOrNull { it is MusicItem.Playlist }
            else -> null
        }
        if (page != null) {
            val songs = (entry(page, "", null) as? Entry.Folder)?.let { songs(it.id) }.orEmpty()
            if (songs.isNotEmpty()) return start(songs)
        }
        val song = results.filterIsInstance<MusicItem.Song>().firstOrNull()
            ?: music.search(query, MusicSearchFilter.SONGS).sections.flatMap { it.items }.filterIsInstance<MusicItem.Song>().firstOrNull()
            ?: throw IllegalStateException("Nothing found for \"$query\"")
        return radio(song.toTrack())
    }

    /** Where the listener left off, even if that was before the phone was restarted. */
    internal suspend fun lastQueue(): MediaItemsWithStartPosition? =
        library.queue()?.let { saved -> start(saved.songs.map { it.toTrack() }, saved.currentIndex, saved.positionMs) }

    private fun start(tracks: List<MusicTrack>, index: Int = 0, positionMs: Long = 0) =
        MediaItemsWithStartPosition(radios.mark(tracks.map { it.toMediaItem() }, radio = null), index, positionMs)

    /** [track] followed by its song radio, as the app's "Start radio". */
    private suspend fun radio(track: MusicTrack, positionMs: Long = 0): MediaItemsWithStartPosition {
        val page = try {
            music.queue(track.videoId, null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null // The song alone, then.
        }
        val disliked = library.dislikedIds.first()
        val more = page?.tracks.orEmpty().filter { it.videoId != track.videoId && it.videoId !in disliked }
        val tracks = listOf(track) + more.map { it.toTrack() }
        return MediaItemsWithStartPosition(radios.mark(tracks.map { it.toMediaItem() }, radio = page), 0, positionMs)
    }

    /** The known track for [videoId], else one built from what the browser sent. */
    private fun track(item: MediaItem, videoId: String): MusicTrack =
        lists.values.asSequence().flatMap { it.value }.filterIsInstance<Entry.Song>().firstOrNull { it.track.videoId == videoId }?.track
            ?: MusicTrack(
                videoId = videoId,
                title = item.mediaMetadata.title?.toString().orEmpty(),
                artists = item.mediaMetadata.artist?.toString().orEmpty(),
                artworkUrl = item.mediaMetadata.artworkUri?.toString(),
            )

    // ---- What's in the folders --------------------------------------------------------------

    private suspend fun load(id: String): List<Entry> {
        lists[id]?.takeIf { it.isFresh() }?.let { return it.value }
        return when {
            id == ROOT -> listOf(
                tab(HOME, R.string.core_player_auto_home, R.drawable.core_player_auto_home, songsAsGrid = true),
                tab(LIBRARY, R.string.core_player_auto_library, R.drawable.core_player_auto_library),
                tab(EXPLORE, R.string.core_player_auto_explore, R.drawable.core_player_auto_explore, songsAsGrid = true),
                tab(DOWNLOADS, R.string.core_player_auto_downloads, R.drawable.core_player_auto_downloads),
            )
            id == LIBRARY -> library()
            id == DOWNLOADS -> songList(id, offline.songs())
            id == LIKED -> songList(id, library.likedSongs.first().map { it.toTrack() })
            id == HISTORY -> songList(id, library.history.first().map { it.toTrack() })
            id == MOST_PLAYED -> songList(id, library.mostPlayed.first().map { it.toTrack() })
            id.startsWith(MY_PLAYLIST) ->
                songList(id, library.playlistSongs(id.removePrefix(MY_PLAYLIST).toLongOrNull() ?: -1).first().map { it.toTrack() })
            id.startsWith(ALBUM) -> songList(id, music.album(id.removePrefix(ALBUM)).tracks.map { it.toTrack() })
            id.startsWith(PLAYLIST) -> songList(id, music.playlist(id.removePrefix(PLAYLIST)).tracks.map { it.toTrack() })
            else -> grouped(id, sections(id))
        }.also {
            // What's on the phone may change at any time, and Home without a connection is a makeshift.
            if (!id.startsWith(LOCAL) && (id !in PAGES || shelves[id]?.isFresh() == true)) lists[id] = Kept(it, clock())
        }
    }

    /** The songs of a list, or of one shelf of a page (`page#index`). */
    private suspend fun songs(listId: String): List<MusicTrack> {
        val at = listId.lastIndexOf(SHELF_SEPARATOR)
        val index = if (at < 0) null else listId.substring(at + 1).toIntOrNull()
        if (index == null) return load(listId).songs()
        return sections(listId.substring(0, at)).getOrNull(index)?.items.orEmpty().filterIsInstance<MusicItem.Song>().map { it.toTrack() }
    }

    private fun List<Entry>.songs() = filterIsInstance<Entry.Song>().map { it.track }

    /** The shelves of a page. */
    private suspend fun sections(id: String): List<MusicSection> {
        shelves[id]?.takeIf { it.isFresh() }?.let { return it.value }
        val found = when {
            id == HOME -> try {
                home()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // No connection: there may still be something to play.
                val saved = offline.songs().map { it.toSong() }
                if (saved.isEmpty()) throw e
                return listOf(MusicSection(context.getString(R.string.core_player_auto_downloads), saved))
            }
            id == EXPLORE -> music.explore().let { page ->
                links = page.links.map { shelvesFolder(it.title, it.target, group = null) }
                moods = page.moods.map { shelvesFolder(it.title, it.target, context.getString(R.string.core_player_auto_moods)) }
                page.sections
            }
            id.startsWith(SHELVES) -> {
                val (browseId, params) = id.removePrefix(SHELVES).split(PARAMS_SEPARATOR, limit = 2).let { it[0] to it.getOrNull(1) }
                music.shelves(BrowseTarget(browseId, params?.ifEmpty { null })).sections
            }
            id.startsWith(ARTIST) -> music.artist(id.removePrefix(ARTIST)).sections
            id.startsWith(SEARCH) -> music.search(id.removePrefix(SEARCH)).sections
            else -> emptyList()
        }
        shelves[id] = Kept(found, clock())
        return found
    }

    /** Explore's ways to other pages, as of when its shelves were loaded. */
    private var links: List<Entry> = emptyList()
    private var moods: List<Entry> = emptyList()

    private fun shelvesFolder(title: String, target: BrowseTarget, group: String?) = Entry.Folder(
        SHELVES + target.browseId + PARAMS_SEPARATOR + target.params.orEmpty(),
        title,
        group = group,
        songsAsGrid = true,
        // It has no picture worth a tile.
        style = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
    )

    /** Home's first row: music at one touch, for when there's no time to look around. */
    private suspend fun shortcuts(savedSongs: Int): List<Entry> {
        val group = context.getString(R.string.core_player_auto_start)
        fun play(id: String, @StringRes title: Int, @DrawableRes icon: Int, songs: Int) = Entry.Play(
            id,
            context.getString(title),
            resource(icon),
            songCount(songs),
            group,
            MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_CATEGORY_GRID_ITEM,
        ).takeIf { songs > 1 }
        val last = library.queue()?.let { it.songs.getOrNull(it.currentIndex) }?.toTrack()
        return listOfNotNull(
            last?.let { Entry.Play(RESUME, context.getString(R.string.core_player_auto_continue), it.artworkUrl?.let(::cover), it.title, group) },
            play(LIKED + SEPARATOR + ANY, R.string.core_player_auto_shuffle_liked, R.drawable.core_player_auto_shuffle, library.likedSongs.first().size),
            play(MOST_PLAYED + SEPARATOR + ALL, R.string.core_player_auto_most_played, R.drawable.core_player_auto_often, library.mostPlayed.first().size),
            play(DOWNLOADS + SEPARATOR + ANY, R.string.core_player_auto_offline, R.drawable.core_player_auto_downloads, savedSongs),
        )
    }

    private fun songCount(count: Int) = context.resources.getQuantityString(R.plurals.core_player_auto_songs, count, count)

    /** What's been played here comes first, then YouTube Music's Home. */
    private suspend fun home(): List<MusicSection> = coroutineScope {
        val own = async {
            try {
                withTimeoutOrNull(PICKS_TIMEOUT_MS) { picks.picks() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        }
        val page = music.home().sections
        val mine = own.await()
        listOf(
            MusicSection(context.getString(R.string.core_player_auto_listen_again), mine?.listenAgain.orEmpty()),
            MusicSection(context.getString(R.string.core_player_auto_quick_picks), mine?.quickPicks.orEmpty()),
        ).filter { it.items.isNotEmpty() } + page
    }

    private suspend fun library(): List<Entry> {
        val account = accountItems()
        val saved = (library.saved.first() + account).distinctBy { it.title to it::class }
        val playlistsOnly = preferences.preferences.first().playlistsOnly
        val playlists = context.getString(R.string.core_player_auto_playlists)
        fun kept(heading: Int, matches: (MusicItem) -> Boolean) =
            context.getString(heading).let { group -> saved.filter(matches).take(MAX_PER_KIND).mapNotNull { entry(it, LIBRARY, group) } }
        val own = if (playlistsOnly) emptyList() else listOf(
            mine(LIKED, R.string.core_player_auto_liked, R.drawable.core_player_auto_liked, library.likedSongs.first().size),
            mine(HISTORY, R.string.core_player_auto_history, R.drawable.core_player_auto_history, library.history.first().size),
            mine(MOST_PLAYED, R.string.core_player_auto_most_played, R.drawable.core_player_auto_often, library.mostPlayed.first().size),
        )
        val lists = library.playlists.first().map {
            Entry.Folder(
                MY_PLAYLIST + it.id,
                it.name,
                songCount(it.songCount),
                artwork = it.artworkUrl?.let(::cover) ?: resource(R.drawable.core_player_auto_playlist),
                mediaType = MediaMetadata.MEDIA_TYPE_PLAYLIST,
                group = playlists,
            )
        } + kept(R.string.core_player_auto_playlists) { it is MusicItem.Playlist }
        if (playlistsOnly) return lists
        return own + lists +
            kept(R.string.core_player_auto_albums) { it is MusicItem.Album } +
            kept(R.string.core_player_auto_artists) { it is MusicItem.Artist }
    }

    private var account: Kept<List<MusicItem>>? = null

    /** The signed-in profile's own library; the phone's is shown without waiting long for it. */
    private suspend fun accountItems(): List<MusicItem> {
        account?.takeIf { it.isFresh() }?.let { return it.value }
        return try {
            withTimeoutOrNull(ACCOUNT_TIMEOUT_MS) { music.accountLibrary() }?.also { account = Kept(it, clock()) }.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun Kept<*>.isFresh() = clock() - at in 0..FRESH_MS

    private fun tab(id: String, @StringRes title: Int, @DrawableRes icon: Int, songsAsGrid: Boolean? = null) =
        Entry.Folder(id, context.getString(title), artwork = resource(icon), songsAsGrid = songsAsGrid)

    private fun mine(id: String, @StringRes title: Int, @DrawableRes icon: Int, songs: Int) = Entry.Folder(
        id,
        context.getString(title),
        songCount(songs),
        artwork = resource(icon),
        mediaType = MediaMetadata.MEDIA_TYPE_PLAYLIST,
        group = context.getString(R.string.core_player_auto_your_music),
        style = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_CATEGORY_LIST_ITEM,
    )

    private fun songList(id: String, tracks: List<MusicTrack>): List<Entry> =
        (if (tracks.size > 1) listOf(Entry.Play(id + SEPARATOR + ANY, context.getString(R.string.core_player_auto_shuffle), resource(R.drawable.core_player_auto_shuffle))) else emptyList()) + tracks.map { Entry.Song(it, id) }

    /** Shelves one after another, each under its title. */
    private fun grouped(id: String, sections: List<MusicSection>): List<Entry> {
        val entries = sections.flatMapIndexed { index, section ->
            section.items.take(MAX_PER_SHELF).mapNotNull { entry(it, "$id$SHELF_SEPARATOR$index", section.title) }
        }
        return if (id == EXPLORE) links + entries + moods else entries
    }

    private fun entry(item: MusicItem, listId: String, group: String?): Entry? = when (item) {
        is MusicItem.Song -> Entry.Song(item.toTrack(), if (listId.startsWith(SEARCH)) listId.substringBeforeLast(SHELF_SEPARATOR) else listId, group)
        is MusicItem.Album -> folder(ALBUM + item.browseId, item, item.artists.joinToString(", ") { it.name }, MediaMetadata.MEDIA_TYPE_ALBUM, group)
        is MusicItem.Playlist -> folder(PLAYLIST + item.browseId, item, item.subtitle, MediaMetadata.MEDIA_TYPE_PLAYLIST, group)
        is MusicItem.Artist -> folder(ARTIST + item.browseId, item, item.subtitle, MediaMetadata.MEDIA_TYPE_ARTIST, group)
    }

    private fun folder(id: String, item: MusicItem, subtitle: String?, mediaType: Int, group: String?) =
        Entry.Folder(id, item.title, subtitle, item.thumbnails.artworkUrl(ARTWORK_SIZE)?.let(::cover), mediaType, group)

    // ---- Items ------------------------------------------------------------------------------

    /** A cover the car can load. The covers saved with downloads are in a folder only this app can read. */
    private fun cover(url: String): Uri? = if (url.startsWith("https://")) ArtworkProvider.uri(context, url) else null

    private fun resource(@DrawableRes id: Int): Uri = Uri.Builder()
        .scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
        .authority(context.packageName)
        .appendPath(context.resources.getResourceTypeName(id))
        .appendPath(context.resources.getResourceEntryName(id))
        .build()

    private fun Entry.toMediaItem(savedIds: Set<String>): MediaItem = when (this) {
        is Entry.Folder -> folder(this)
        // The list travels in the id, so choosing the song can queue the list it's in.
        is Entry.Song -> track.toMediaItem().let { item ->
            val metadata = item.mediaMetadata
            val extras = (metadata.extras?.let(::Bundle) ?: Bundle()).apply {
                group?.let { putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, it) }
                // The car marks it: these play without a connection.
                if (track.videoId in savedIds) putLong(MediaConstants.EXTRAS_KEY_DOWNLOAD_STATUS, MediaConstants.EXTRAS_VALUE_STATUS_DOWNLOADED)
            }
            item.buildUpon()
                .setMediaId(listId + SEPARATOR + track.videoId)
                .setMediaMetadata(metadata.buildUpon().setArtworkUri(track.artworkUrl?.let(::cover)).setExtras(extras).build())
                .build()
        }
        is Entry.Play -> MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setSubtitle(subtitle)
                    .setArtworkUri(artwork)
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .setExtras(
                        Bundle().apply {
                            group?.let { putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, it) }
                            style?.let { putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_SINGLE_ITEM, it) }
                        },
                    )
                    .build(),
            )
            .build()
    }

    private fun folder(entry: Entry.Folder): MediaItem = MediaItem.Builder()
        .setMediaId(entry.id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(entry.title)
                .setSubtitle(entry.subtitle)
                .setArtworkUri(entry.artwork)
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(entry.mediaType)
                .setExtras(
                    Bundle().apply {
                        entry.group?.let { putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, it) }
                        if (entry.songsAsGrid == true) {
                            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM)
                        }
                        entry.style?.let { putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_SINGLE_ITEM, it) }
                    },
                )
                .build(),
        )
        .build()

    private fun <T> List<T>.page(page: Int, pageSize: Int): List<T> {
        if (pageSize <= 0 || pageSize == Int.MAX_VALUE) return this
        val from = (page.toLong() * pageSize).coerceAtMost(size.toLong()).toInt()
        return subList(from, (from.toLong() + pageSize).coerceAtMost(size.toLong()).toInt())
    }

    /** "list|videoId" → (list, videoId); a bare id → (null, id). */
    private fun String.split(): Pair<String?, String> {
        val at = lastIndexOf(SEPARATOR)
        return if (at < 0) null to this else substring(0, at) to substring(at + 1)
    }

    private fun <T> future(block: suspend () -> T): ListenableFuture<T> {
        val result = SettableFuture.create<T>()
        scope.launch {
            try {
                result.set(block())
            } catch (e: CancellationException) {
                result.cancel(false)
                throw e
            } catch (e: Exception) {
                result.setException(e)
            }
        }
        return result
    }

    /** Network and parsing failures become a library error rather than a crash in the car. */
    private fun <T : Any> libraryFuture(block: suspend () -> LibraryResult<T>): ListenableFuture<LibraryResult<T>> =
        future<LibraryResult<T>> {
            val result: LibraryResult<T> = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LibraryResult.ofError<T>(SessionError.ERROR_IO)
            }
            result
        }

    internal companion object {
        const val ROOT = "root"
        const val HOME = "home"
        const val EXPLORE = "explore"
        val PAGES = setOf(HOME, EXPLORE)

        /** Starts the ids of lists that are read from the phone each time. */
        const val LOCAL = "phone/"
        const val LIBRARY = "phone/library"
        const val DOWNLOADS = "phone/downloads"
        const val LIKED = "phone/liked"
        const val HISTORY = "phone/history"
        const val MOST_PLAYED = "phone/most-played"
        const val MY_PLAYLIST = "phone/playlist/"
        const val SHELVES = "shelves/"
        const val ALBUM = "album/"
        const val PLAYLIST = "playlist/"
        const val ARTIST = "artist/"
        const val SEARCH = "search/"
        const val SEPARATOR = '|'
        const val SHELF_SEPARATOR = '#'
        const val PARAMS_SEPARATOR = '?'

        /** In place of a song: any of the list, in any order. */
        const val ANY = "shuffle"

        /** In place of a song: the whole list, from the top. */
        const val ALL = "all"

        /** The queue as it was left. */
        const val RESUME = "resume"
        const val ARTWORK_SIZE = 256
        private const val PLAYLIST_FOCUS = "vnd.android.cursor.item/playlist"
        private const val MAX_KEPT = 40

        /** A drive isn't the time for scrolling through long lists, and what's sent at once is limited. */
        private const val MAX_PER_SHELF = 12
        private const val MAX_PER_KIND = 50
        private const val FRESH_MS = 20 * 60_000L
        private const val PICKS_TIMEOUT_MS = 5_000L
        private const val ACCOUNT_TIMEOUT_MS = 6_000L
    }
}
