package com.utube.core.download

import android.net.Uri
import com.utube.core.download.db.DownloadDao
import com.utube.core.player.music.MusicTrack
import com.utube.core.player.music.OfflineAudio
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** Finished audio-only downloads, for the music player to play instead of streaming. */
internal class DownloadedAudio @Inject constructor(private val dao: DownloadDao, private val folder: SongFolder) : OfflineAudio {
    override suspend fun uri(videoId: String): Uri? {
        val download = dao.get(videoId)?.toModel() ?: return null
        if (download.state != DownloadState.DONE || !download.isAudioOnly) return null
        val path = download.filePath ?: return null
        return withContext(Dispatchers.IO) {
            if (path.isMediaUri()) Uri.parse(path).takeIf(folder::exists) else File(path).takeIf { it.exists() }?.let(Uri::fromFile)
        }
    }

    override suspend fun songs(): List<MusicTrack> = dao.observeAll().first()
        .map { it.toModel() }
        .filter { it.state == DownloadState.DONE && it.isAudioOnly }
        // Other apps (Android Auto) can't read our files, so artwork stays the web thumbnail.
        .map { download -> download.toMusicTrack().let { it.copy(artworkUrl = download.thumbnailUrl ?: it.artworkUrl) } }
}

/** A downloaded song as a queue entry, with its saved cover when there is one. */
fun Download.toMusicTrack(): MusicTrack = MusicTrack(
    videoId = videoId,
    title = title,
    artists = channelName,
    artistId = artistId,
    album = album,
    albumId = albumId,
    artworkUrl = artworkPath?.let { "file://$it" } ?: thumbnailUrl,
    durationSeconds = durationSeconds?.toInt(),
)
