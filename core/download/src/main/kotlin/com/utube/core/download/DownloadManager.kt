package com.utube.core.download

import com.utube.core.extractor.model.ResolvedVideo
import com.utube.core.player.music.MusicTrack
import kotlinx.coroutines.flow.Flow

/** Offline copies of videos and songs. Downloads run in the background and survive app restarts. */
interface DownloadManager {
    /** All downloads, newest first. */
    val downloads: Flow<List<Download>>

    fun observe(videoId: String): Flow<Download?>

    /** The finished download of [videoId] whose file still exists, if any. */
    suspend fun completed(videoId: String): Download?

    /** Qualities [video] can be downloaded in, best first, audio only last. */
    fun options(video: ResolvedVideo): List<DownloadOption>

    /** Starts (or restarts) downloading [video] in [option]'s quality. */
    suspend fun start(video: ResolvedVideo, option: DownloadOption)

    /**
     * Saves a song's audio for offline listening. Songs already saved or on their way are left
     * alone; a failed one is tried again.
     *
     * [folder] is the name of the playlist or album it's downloaded with: the song goes into a folder
     * named like that. A song so far on its own moves there; one in another playlist's folder stays.
     */
    suspend fun startSong(track: MusicTrack, folder: String? = null)

    /** Tries a failed download again, in the quality first picked. */
    suspend fun retry(videoId: String)

    /** Cancels a running download, or removes a finished one and its file. */
    suspend fun delete(videoId: String)
}
