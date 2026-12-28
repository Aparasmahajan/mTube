package com.utube.core.player.music

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionError
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.utube.core.data.repository.MusicLibraryRepository
import com.utube.core.extractor.music.MusicExtractor
import com.utube.core.extractor.music.MusicItem
import com.utube.core.extractor.music.MusicSearchFilter
import com.utube.core.extractor.music.MusicSection
import com.utube.core.extractor.music.artworkUrl
import com.utube.core.player.R
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * What Android Auto (and other media browsers) show of the music app: YouTube Music's Home
 * shelves, with their albums, playlists and artists to browse into, the songs saved on the
 * device, and search. Choosing a song plays the list it's in from there; a lone song (a search
 * result, a voice request) starts its radio, as in the app.
 */
@OptIn(UnstableApi::class)
@Singleton
internal class MusicLibraryTree @Inject constructor(
    @ApplicationContext private val context: Context,
    private val music: MusicExtractor,
    private val offline: OfflineAudio,
    private val library: MusicLibraryRepository,
    private val radios: RadioQueues,
) : MediaLibrarySession.Callback {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** A node's children, as last loaded: browsing pages through them, playing queues from them. */
    private val children = ConcurrentHashMap<String, List<Entry>>()
    private var homeSections: List<MusicSection>? = null

    private sealed interface Entry {
        data class Folder(val id: String, val title: String, val subtitle: String?, val artworkUrl: String?, val mediaType: Int) : Entry
        data class Song(val track: MusicTrack) : Entry
    }

    override fun onGetLibraryRoot(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> =
        Futures.immediateFuture(LibraryResult.ofItem(folder(Entry.Folder(ROOT, "", null, null, MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)), params))

    override fun onGetChildren(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = libraryFuture {
        LibraryResult.ofItemList(load(parentId).page(page, pageSize).map { it.toMediaItem(parentId) }, params)
    }

    override fun onGetItem(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> {
        val (parentId, videoId) = mediaId.split()
        val entry = children.values.asSequence().flatten().firstOrNull {
            (it is Entry.Folder && it.id == mediaId) || (it is Entry.Song && it.track.videoId == videoId)
        }
        return Futures.immediateFuture(
            entry?.let { LibraryResult.ofItem(it.toMediaItem(parentId ?: ROOT), null) }
                ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE),
        )
    }

    override fun onSearch(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<Void>> {
        scope.launch {
            val count = runCatching { load(SEARCH + query).size }.getOrDefault(0)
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
        val parentId = SEARCH + query
        LibraryResult.ofItemList(load(parentId).page(page, pageSize).map { it.toMediaItem(parentId) }, params)
    }

    /** A song chosen in the car, or a voice request ("play … on uTube Music"), becomes a queue. */
    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = future {
        val single = mediaItems.singleOrNull()
        val query = single?.requestMetadata?.searchQuery
        when {
            single != null && single.mediaId.isEmpty() && query != null -> {
                val first = load(SEARCH + query).filterIsInstance<Entry.Song>().firstOrNull()?.track
                    ?: throw IllegalStateException("Nothing found for \"$query\"")
                MediaSession.MediaItemsWithStartPosition(radio(first), 0, 0)
            }
            single != null -> {
                val (parentId, videoId) = single.mediaId.split()
                val songs = parentId?.let { load(it) }.orEmpty().filterIsInstance<Entry.Song>().map { it.track }
                val index = songs.indexOfFirst { it.videoId == videoId }
                if (songs.size > 1 && index >= 0) {
                    MediaSession.MediaItemsWithStartPosition(radios.mark(songs.map { it.toMediaItem() }, radio = null), index, startPositionMs)
                } else {
                    MediaSession.MediaItemsWithStartPosition(radio(songs.getOrNull(index) ?: track(single, videoId)), 0, startPositionMs)
                }
            }
            else -> MediaSession.MediaItemsWithStartPosition(
                radios.mark(mediaItems.map { item -> track(item, item.mediaId.split().second).toMediaItem() }, radio = null),
                startIndex,
                startPositionMs,
            )
        }
    }

    /** "Add to queue" from a browser: the items as the player wants them. */
    override fun onAddMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
    ): ListenableFuture<MutableList<MediaItem>> = Futures.immediateFuture(
        mediaItems.map { item -> track(item, item.mediaId.split().second).toMediaItem() }.toMutableList(),
    )

    private suspend fun load(parentId: String): List<Entry> {
        // What's on the phone may have changed since; YouTube's lists are kept.
        children[parentId]?.let { if (!parentId.startsWith(LOCAL)) return it }
        val entries: List<Entry> = when {
            parentId == ROOT -> listOf(
                Entry.Folder(HOME, context.getString(R.string.core_player_auto_home), null, null, MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
                Entry.Folder(LIKED, context.getString(R.string.core_player_auto_liked), null, null, MediaMetadata.MEDIA_TYPE_PLAYLIST),
                Entry.Folder(PLAYLISTS, context.getString(R.string.core_player_auto_playlists), null, null, MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
                Entry.Folder(DOWNLOADS, context.getString(R.string.core_player_auto_downloads), null, null, MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
            )
            parentId == HOME -> music.home().sections.also { homeSections = it }.mapIndexed { index, section ->
                Entry.Folder(
                    id = SHELF + index,
                    title = section.title ?: context.getString(R.string.core_player_auto_home),
                    subtitle = null,
                    artworkUrl = section.items.firstOrNull()?.thumbnails?.artworkUrl(ARTWORK_SIZE),
                    mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
                )
            }
            parentId.startsWith(SHELF) -> {
                val sections = homeSections ?: music.home().sections.also { homeSections = it }
                sections.getOrNull(parentId.removePrefix(SHELF).toIntOrNull() ?: -1)?.items.orEmpty().mapNotNull(::entry)
            }
            parentId == DOWNLOADS -> offline.songs().map { Entry.Song(it) }
            parentId == LIKED -> library.likedSongs.first().map { Entry.Song(it.toTrack()) }
            parentId == PLAYLISTS -> library.playlists.first().map {
                Entry.Folder(MY_PLAYLIST + it.id, it.name, null, it.artworkUrl, MediaMetadata.MEDIA_TYPE_PLAYLIST)
            } + library.saved.first().mapNotNull(::entry)
            parentId.startsWith(MY_PLAYLIST) -> library.playlistSongs(parentId.removePrefix(MY_PLAYLIST).toLongOrNull() ?: -1).first()
                .map { Entry.Song(it.toTrack()) }
            parentId.startsWith(ALBUM) -> music.album(parentId.removePrefix(ALBUM)).tracks.map { Entry.Song(it.toTrack()) }
            parentId.startsWith(PLAYLIST) -> music.playlist(parentId.removePrefix(PLAYLIST)).tracks.map { Entry.Song(it.toTrack()) }
            parentId.startsWith(ARTIST) -> music.artist(parentId.removePrefix(ARTIST)).sections
                .firstOrNull { it.isSongList }?.items.orEmpty().mapNotNull(::entry)
            parentId.startsWith(SEARCH) -> music.search(parentId.removePrefix(SEARCH), MusicSearchFilter.SONGS).sections
                .flatMap { it.items }.mapNotNull(::entry)
            else -> emptyList()
        }
        children[parentId] = entries
        return entries
    }

    private fun entry(item: MusicItem): Entry? = when (item) {
        is MusicItem.Song -> Entry.Song(item.toTrack())
        is MusicItem.Album -> Entry.Folder(
            ALBUM + item.browseId,
            item.title,
            item.artists.joinToString(", ") { it.name },
            item.thumbnails.artworkUrl(ARTWORK_SIZE),
            MediaMetadata.MEDIA_TYPE_ALBUM,
        )
        is MusicItem.Playlist -> Entry.Folder(
            PLAYLIST + item.browseId,
            item.title,
            item.subtitle,
            item.thumbnails.artworkUrl(ARTWORK_SIZE),
            MediaMetadata.MEDIA_TYPE_PLAYLIST,
        )
        is MusicItem.Artist -> Entry.Folder(
            ARTIST + item.browseId,
            item.title,
            item.subtitle,
            item.thumbnails.artworkUrl(ARTWORK_SIZE),
            MediaMetadata.MEDIA_TYPE_ARTIST,
        )
    }

    /** [track] followed by its song radio, as the app's "Start radio". */
    private suspend fun radio(track: MusicTrack): List<MediaItem> {
        val page = try {
            music.queue(track.videoId, null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null // The song alone, then.
        }
        val tracks = listOf(track) + page?.tracks.orEmpty().filter { it.videoId != track.videoId }.map { it.toTrack() }
        return radios.mark(tracks.map { it.toMediaItem() }, radio = page)
    }

    /** The known track for [videoId], else one built from what the browser sent. */
    private fun track(item: MediaItem, videoId: String): MusicTrack =
        children.values.asSequence().flatten().filterIsInstance<Entry.Song>().firstOrNull { it.track.videoId == videoId }?.track
            ?: MusicTrack(
                videoId = videoId,
                title = item.mediaMetadata.title?.toString().orEmpty(),
                artists = item.mediaMetadata.artist?.toString().orEmpty(),
                artworkUrl = item.mediaMetadata.artworkUri?.toString(),
            )

    private fun Entry.toMediaItem(parentId: String): MediaItem = when (this) {
        is Entry.Folder -> folder(this)
        // The parent travels in the id, so choosing the song can queue the list it's in.
        is Entry.Song -> track.toMediaItem().buildUpon().setMediaId(parentId + SEPARATOR + track.videoId).build()
    }

    private fun folder(entry: Entry.Folder): MediaItem = MediaItem.Builder()
        .setMediaId(entry.id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(entry.title)
                .setSubtitle(entry.subtitle)
                .setArtworkUri(entry.artworkUrl?.let(Uri::parse))
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(entry.mediaType)
                .setExtras(Bundle())
                .build(),
        )
        .build()

    private fun <T> List<T>.page(page: Int, pageSize: Int): List<T> {
        if (pageSize <= 0 || pageSize == Int.MAX_VALUE) return this
        val from = (page.toLong() * pageSize).coerceAtMost(size.toLong()).toInt()
        return subList(from, (from + pageSize).coerceAtMost(size))
    }

    /** "parent|videoId" → (parent, videoId); a bare id → (null, id). */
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

    private companion object {
        const val ROOT = "root"
        const val HOME = "home"
        const val LOCAL = "phone/"
        const val DOWNLOADS = "phone/downloads"
        const val LIKED = "phone/liked"
        const val PLAYLISTS = "phone/playlists"
        const val MY_PLAYLIST = "phone/playlist/"
        const val SHELF = "home/shelf/"
        const val ALBUM = "album/"
        const val PLAYLIST = "playlist/"
        const val ARTIST = "artist/"
        const val SEARCH = "search/"
        const val SEPARATOR = '|'
        const val ARTWORK_SIZE = 256
    }
}
