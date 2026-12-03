package com.utube.feature.downloads

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.utube.core.download.Download
import com.utube.core.download.DownloadManager
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class DownloadsViewModel @Inject constructor(
    private val downloads: DownloadManager,
) : ViewModel() {

    /** Null until the first read from the database. */
    val items: StateFlow<List<Download>?> = downloads.downloads
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun retry(videoId: String) {
        viewModelScope.launch { downloads.retry(videoId) }
    }

    fun delete(videoId: String) {
        viewModelScope.launch { downloads.delete(videoId) }
    }
}
