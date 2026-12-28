package com.utube.feature.albumsartists

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.utube.core.download.Download
import com.utube.core.download.DownloadManager
import com.utube.core.download.DownloadState
import com.utube.core.download.toMusicTrack
import com.utube.core.player.music.MusicController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Downloaded songs, newest first: saved ones play offline; the rest show progress or an error. */
data class MusicDownloadsState(
    val isLoading: Boolean = true,
    val downloads: List<Download> = emptyList(),
) {
    /** Songs that play offline, in list order. */
    val saved: List<Download> get() = downloads.filter { it.state == DownloadState.DONE }
}

@HiltViewModel
class MusicDownloadsViewModel @Inject constructor(
    private val downloads: DownloadManager,
    private val player: MusicController,
) : ViewModel() {

    val state: StateFlow<MusicDownloadsState> = downloads.downloads
        .map { all -> MusicDownloadsState(isLoading = false, downloads = all.filter { it.isAudioOnly }) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MusicDownloadsState())

    /** Plays the saved songs, starting from [download]. */
    fun play(download: Download) {
        val saved = state.value.saved
        val index = saved.indexOfFirst { it.videoId == download.videoId }
        if (index < 0) return
        player.play(saved.map { it.toMusicTrack() }, index)
    }

    fun playAll(shuffle: Boolean) {
        val saved = state.value.saved
        if (saved.isNotEmpty()) player.play(saved.map { it.toMusicTrack() }, shuffle = shuffle)
    }

    fun retry(videoId: String) {
        viewModelScope.launch { downloads.retry(videoId) }
    }

    /** Cancels a download in progress, or deletes a saved song's file. */
    fun remove(videoId: String) {
        viewModelScope.launch { downloads.delete(videoId) }
    }
}
