package com.utube.feature.albumsartists

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface PageState<out T> {
    data object Loading : PageState<Nothing>
    data class Error(val error: Throwable) : PageState<Nothing>
    data class Ready<T>(val page: T) : PageState<T>
}

/** Loads one browse page by the route's id, with retry. */
abstract class BrowsePageViewModel<T>(savedStateHandle: SavedStateHandle) : ViewModel() {
    protected val browseId: String = checkNotNull(savedStateHandle[BROWSE_ID_ARG]) { "Browse route without an id" }

    protected val mutableState = MutableStateFlow<PageState<T>>(PageState.Loading)
    val state: StateFlow<PageState<T>> = mutableState.asStateFlow()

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

@HiltViewModel
class AlbumViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val music: MusicExtractor,
    private val player: MusicController,
) : BrowsePageViewModel<AlbumPage>(savedStateHandle) {

    init {
        load()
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
) : BrowsePageViewModel<ArtistPage>(savedStateHandle) {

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
) : BrowsePageViewModel<MusicPlaylistPage>(savedStateHandle) {

    private val _paging = MutableStateFlow(PlaylistPaging())
    val paging: StateFlow<PlaylistPaging> = _paging.asStateFlow()
    private var moreJob: Job? = null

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
}
