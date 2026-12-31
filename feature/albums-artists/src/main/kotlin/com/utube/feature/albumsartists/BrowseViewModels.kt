package com.utube.feature.albumsartists

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.utube.core.data.repository.MusicLibraryRepository
import com.utube.core.download.DownloadManager
import com.utube.core.download.DownloadState
import com.utube.core.extractor.music.AlbumPage
import com.utube.core.extractor.music.ArtistPage
import com.utube.core.extractor.music.MusicExtractor
import com.utube.core.extractor.music.MusicItem
import com.utube.core.extractor.music.MusicPlaylistPage
import com.utube.core.extractor.music.WatchTarget
import com.utube.core.player.music.MusicController
import com.utube.core.player.music.toTrack
import com.utube.feature.albumsartists.navigation.BROWSE_ID_ARG
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface PageState<out T> {
    data object Loading : PageState<Nothing>
    data class Error(val error: Throwable) : PageState<Nothing>
    data class Ready<T>(val page: T) : PageState<T>
}

/** Loads one browse page by the route's id, with retry. */
abstract class BrowsePageViewModel<T>(
    savedStateHandle: SavedStateHandle,
    private val library: MusicLibraryRepository,
) : ViewModel() {
    protected val browseId: String = checkNotNull(savedStateHandle[BROWSE_ID_ARG]) { "Browse route without an id" }

    protected val mutableState = MutableStateFlow<PageState<T>>(PageState.Loading)
    val state: StateFlow<PageState<T>> = mutableState.asStateFlow()

    /** Whether this page is kept in the library. */
    val isSaved: StateFlow<Boolean> = library.saved
        .map { items -> items.any { it.browseId == browseId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** The page as the library lists it. */
    protected abstract fun T.toItem(): MusicItem

    fun toggleSaved() {
        val item = page?.toItem() ?: return
        viewModelScope.launch { library.setSaved(item, library.saved.first().none { it.browseId == browseId }) }
    }

    protected abstract suspend fun fetch(): T

    protected fun load() {
        mutableState.value = PageState.Loading
        viewModelScope.launch {
            mutableState.value = try {
                PageState.Ready(fetch())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PageState.Error(e)
            }
        }
    }

    fun retry() = load()

    protected val page: T? get() = (state.value as? PageState.Ready)?.page
}

private val MusicItem.browseId: String?
    get() = when (this) {
        is MusicItem.Song -> null
        is MusicItem.Album -> browseId
        is MusicItem.Artist -> browseId
        is MusicItem.Playlist -> browseId
    }

/** How much of an album or playlist is saved for offline listening. */
data class CollectionDownload(val total: Int = 0, val saved: Int = 0, val inProgress: Int = 0) {
    val isComplete: Boolean get() = total > 0 && saved == total
    val isDownloading: Boolean get() = inProgress > 0
}

/** Tracks [tracks] against the download list. */
internal fun collectionDownload(
    downloads: DownloadManager,
    tracks: Flow<List<MusicItem.Song>>,
    scope: CoroutineScope,
): StateFlow<CollectionDownload> =
    combine(tracks, downloads.downloads) { songs, all ->
        val states = all.associate { it.videoId to it.state }
        val ids = songs.map { it.videoId }.distinct()
        CollectionDownload(
            total = ids.size,
            saved = ids.count { states[it] == DownloadState.DONE },
            inProgress = ids.count { states[it] == DownloadState.QUEUED || states[it] == DownloadState.RUNNING },
        )
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), CollectionDownload())

private val <T> BrowsePageViewModel<T>.readyPages: Flow<T>
    get() = state.mapNotNull { (it as? PageState.Ready)?.page }

@HiltViewModel
class AlbumViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val music: MusicExtractor,
    private val player: MusicController,
    private val downloads: DownloadManager,
    library: MusicLibraryRepository,
) : BrowsePageViewModel<AlbumPage>(savedStateHandle, library) {

    override fun AlbumPage.toItem() = MusicItem.Album(browseId, title, artists, year, thumbnails, kindText)

    val download: StateFlow<CollectionDownload> = collectionDownload(downloads, readyPages.map { it.tracks }, viewModelScope)

    init {
        load()
    }

    /** Saves every track for offline listening, in a folder named after the album. */
    fun downloadAll() {
        val album = page ?: return
        viewModelScope.launch { album.tracks.forEach { downloads.startSong(it.toTrack(), folder = album.title) } }
    }

    override suspend fun fetch() = music.album(browseId)

    /** Plays the album from [index], in order. */
    fun play(index: Int = 0) {
        val album = page ?: return
        player.play(album.tracks.map { it.toTrack() }, index)
    }

    fun shuffle() {
        val album = page ?: return
        player.play(album.tracks.map { it.toTrack() }, shuffle = true)
    }

    fun playOther(song: MusicItem.Song) = player.startRadio(song.toTrack())
}

@HiltViewModel
class ArtistViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val music: MusicExtractor,
    private val player: MusicController,
    library: MusicLibraryRepository,
) : BrowsePageViewModel<ArtistPage>(savedStateHandle, library) {

    override fun ArtistPage.toItem() = MusicItem.Artist(browseId, name, audienceText ?: subscribersText, thumbnails)

    init {
        load()
    }

    override suspend fun fetch() = music.artist(browseId)

    fun shuffle() = page?.shuffle?.let(::playTarget)

    fun radio() = page?.radio?.let(::playTarget)

    /** Top songs play in order from the tapped one, then continue as the shelf's list. */
    fun playTopSong(songs: List<MusicItem.Song>, index: Int) = player.play(songs.map { it.toTrack() }, index)

    fun play(song: MusicItem.Song) = player.startRadio(song.toTrack())

    private fun playTarget(target: WatchTarget) {
        val playlistId = target.playlistId ?: return
        player.playQueue(playlistId, target.videoId, shuffle = false)
    }
}

data class PlaylistPaging(val isLoadingMore: Boolean = false, val error: Throwable? = null)

@HiltViewModel
class MusicPlaylistViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val music: MusicExtractor,
    private val player: MusicController,
    private val downloads: DownloadManager,
    library: MusicLibraryRepository,
) : BrowsePageViewModel<MusicPlaylistPage>(savedStateHandle, library) {

    override fun MusicPlaylistPage.toItem() = MusicItem.Playlist(this@MusicPlaylistViewModel.browseId, title, author ?: subtitle, thumbnails)

    private val _paging = MutableStateFlow(PlaylistPaging())
    val paging: StateFlow<PlaylistPaging> = _paging.asStateFlow()
    private var moreJob: Job? = null

    val download: StateFlow<CollectionDownload> = collectionDownload(downloads, readyPages.map { it.tracks }, viewModelScope)

    /**
     * Saves the whole playlist for offline listening in a folder named after it, fetching the pages not loaded yet first
     * (up to [MAX_DOWNLOAD_TRACKS] songs).
     */
    fun downloadAll() {
        val playlist = page ?: return
        viewModelScope.launch {
            val tracks = playlist.tracks.toMutableList()
            var continuation = playlist.continuation
            try {
                while (continuation != null && tracks.size < MAX_DOWNLOAD_TRACKS) {
                    val more = music.playlistMore(continuation)
                    tracks += more.tracks
                    continuation = more.continuation
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Save what we have; the rest can be added by downloading again later.
                _paging.value = PlaylistPaging(error = e)
            }
            tracks.distinctBy { it.videoId }.take(MAX_DOWNLOAD_TRACKS).forEach { downloads.startSong(it.toTrack(), folder = playlist.title) }
        }
    }

    init {
        load()
    }

    override suspend fun fetch() = music.playlist(browseId)

    fun loadMore() {
        val playlist = page ?: return
        val continuation = playlist.continuation ?: return
        if (moreJob?.isActive == true) return
        _paging.value = PlaylistPaging(isLoadingMore = true)
        moreJob = viewModelScope.launch {
            try {
                val more = music.playlistMore(continuation)
                mutableState.update { current ->
                    if (current !is PageState.Ready) return@update current
                    PageState.Ready(current.page.copy(tracks = current.page.tracks + more.tracks, continuation = more.continuation))
                }
                _paging.value = PlaylistPaging()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _paging.value = PlaylistPaging(error = e)
            }
        }
    }

    fun play(index: Int = 0) {
        val playlist = page ?: return
        player.play(playlist.tracks.map { it.toTrack() }, index)
    }

    fun shuffle() {
        val playlist = page ?: return
        player.play(playlist.tracks.map { it.toTrack() }, shuffle = true)
    }

    private companion object {
        const val MAX_DOWNLOAD_TRACKS = 500
    }
}
