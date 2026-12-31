package com.utube.core.testing

import com.utube.core.download.Download
import com.utube.core.download.DownloadManager
import com.utube.core.download.DownloadOption
import com.utube.core.download.DownloadState
import com.utube.core.extractor.model.ResolvedVideo
import com.utube.core.player.music.MusicTrack
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

class FakeDownloadManager : DownloadManager {
    val all = MutableStateFlow<List<Download>>(emptyList())
    val completed = mutableMapOf<String, Download>()
    val options = mutableListOf<DownloadOption>()
    val started = mutableListOf<Pair<String, DownloadOption>>()
    val deleted = mutableListOf<String>()
    val retried = mutableListOf<String>()

    override val downloads: Flow<List<Download>> = all

    override fun observe(videoId: String): Flow<Download?> = all.map { list -> list.firstOrNull { it.videoId == videoId } }

    override suspend fun completed(videoId: String): Download? = completed[videoId]

    override fun options(video: ResolvedVideo): List<DownloadOption> = options

    override suspend fun start(video: ResolvedVideo, option: DownloadOption) {
        started += video.details.id to option
    }

    val songs = mutableListOf<MusicTrack>()

    /** The folder each song was last asked for in, by video id. */
    val folders = mutableMapOf<String, String?>()

    override suspend fun startSong(track: MusicTrack, folder: String?) {
        songs += track
        folders[track.videoId] = folder
        if (all.value.none { it.videoId == track.videoId }) {
            all.value = all.value + testDownload(track.videoId, DownloadState.QUEUED, path = null).copy(title = track.title, height = null)
        }
    }

    override suspend fun retry(videoId: String) {
        retried += videoId
    }

    override suspend fun delete(videoId: String) {
        deleted += videoId
        all.value = all.value.filterNot { it.videoId == videoId }
    }
}

fun testDownload(
    videoId: String,
    state: DownloadState = DownloadState.DONE,
    path: String? = "/files/$videoId.mp4",
) = Download(
    videoId = videoId, title = "Video $videoId", channelName = "Channel", thumbnailUrl = null, durationSeconds = 125,
    qualityLabel = "720p", height = 720, state = state, downloadedBytes = 10, totalBytes = 10,
    filePath = path, createdAt = 0, error = null,
)
