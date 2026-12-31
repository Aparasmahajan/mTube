package com.utube.core.download

enum class DownloadState { QUEUED, RUNNING, DONE, FAILED }

/** One downloaded (or downloading) video. There is at most one download per video. */
data class Download(
    val videoId: String,
    val title: String,
    val channelName: String,
    val thumbnailUrl: String?,
    val durationSeconds: Long?,
    /** What the user picked, e.g. "1080p" or "Audio". */
    val qualityLabel: String,
    /** Picked video height; null for audio only. */
    val height: Int?,
    val state: DownloadState,
    val downloadedBytes: Long,
    val totalBytes: Long?,
    /** Absolute path of the finished file; for songs in the phone's Music folder, their `content:` address. */
    val filePath: String?,
    val createdAt: Long,
    val error: String?,
    /** Songs only (music app): album and the ids behind the credits. */
    val album: String? = null,
    val artistId: String? = null,
    val albumId: String? = null,
    /** Cover or thumbnail saved next to the file, so it shows offline. */
    val artworkPath: String? = null,
    /** Songs only: the playlist or album it was downloaded with, and so the folder it's in. */
    val folder: String? = null,
) {
    val isAudioOnly: Boolean get() = height == null

    /** 0..1, or null while the size is unknown. */
    val progress: Float?
        get() = totalBytes?.takeIf { it > 0 }?.let { (downloadedBytes.toFloat() / it).coerceIn(0f, 1f) }
}

/** A quality the user can download. */
data class DownloadOption(
    /** Null for audio only. */
    val height: Int?,
    val label: String,
    /** "MP4", "WebM" or "M4A"… */
    val container: String,
    /** Approximate size of the file, when YouTube reports stream lengths. */
    val sizeBytes: Long?,
)
