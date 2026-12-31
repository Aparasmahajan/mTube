package com.utube.core.download

import android.content.Context
import com.utube.core.data.model.AudioQuality
import com.utube.core.data.music.FreeMusicFinder
import com.utube.core.data.repository.StreamRepository
import com.utube.core.data.repository.UserPreferencesRepository
import com.utube.core.download.db.DownloadDao
import com.utube.core.download.db.DownloadEntity
import com.utube.core.extractor.ExtractorException
import com.utube.core.integrations.FreeQuality
import com.utube.core.network.UserAgents
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** Whether the connection failed, also when looking up the song: another try may work. A few causes deep, as sources wrap them. */
internal val Throwable.isNetworkTrouble: Boolean
    get() = generateSequence(this) { it.cause }.take(8).any { it is IOException || it is ExtractorException.Network }

/** Does one download: resolve fresh stream URLs, fetch the streams, mux, record the result. */
internal class DownloadEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: DownloadDao,
    private val streams: StreamRepository,
    private val client: OkHttpClient,
    private val preferences: UserPreferencesRepository,
    private val songs: SongFolder,
    private val free: FreeMusicFinder,
) {
    private val downloader = ChunkedDownloader(client, UserAgents.DESKTOP)

    suspend fun title(videoId: String): String? = dao.get(videoId)?.title

    /**
     * @param onProgress called with (downloaded, total) bytes; total is null while unknown.
     * @throws Exception worth another try later if it [isNetworkTrouble], otherwise permanent.
     */
    suspend fun run(videoId: String, onProgress: suspend (Long, Long?) -> Unit) = withContext(Dispatchers.IO) {
        val entity = dao.get(videoId) ?: return@withContext
        if (entity.qualityLabel == FormatSelection.SONG_LABEL && saveFromElsewhere(entity, onProgress)) return@withContext
        // Stream URLs expire, so always resolve again rather than trusting anything stored.
        val video = streams.getVideo(videoId)
        val plan = when (entity.qualityLabel) {
            FormatSelection.SONG_LABEL -> FormatSelection.songPlan(video.streams, preferences.preferences.first().downloadQuality)
            else -> FormatSelection.plan(video.streams, entity.height)
        } ?: throw IllegalStateException("${entity.qualityLabel} is no longer available for this video")

        val total = plan.sizeBytes
        var downloaded = 0L
        var lastReport = 0L
        dao.updateProgress(videoId, DownloadState.RUNNING.name, 0, total)
        val report: suspend (Long) -> Unit = { bytes ->
            downloaded += bytes
            val now = System.currentTimeMillis()
            if (now - lastReport >= PROGRESS_INTERVAL_MS) {
                lastReport = now
                dao.updateProgress(videoId, DownloadState.RUNNING.name, downloaded, total)
                onProgress(downloaded, total)
            }
        }

        val dir = DefaultDownloadManager.downloadsDir(context)
        // Part files carry the itag, so a resumed download never appends a different format.
        val audioPart = File(dir, "$videoId.a${plan.audio.itag}.part")
        val videoPart = plan.video?.let { format ->
            File(dir, "$videoId.v${format.itag}.part").also { downloader.download(format.url, format.contentLength, it, report) }
        }
        downloader.download(plan.audio.url, plan.audio.contentLength, audioPart, report)

        if (entity.qualityLabel == FormatSelection.SONG_LABEL) {
            // Asked for again: its playlist may have been downloaded meanwhile.
            val folder = dao.get(videoId)?.folder
            val saved = songs.save(audioPart, plan.container, entity.title, entity.channelName, entity.album, folder)
            if (saved != null) {
                val size = audioPart.length()
                audioPart.delete()
                dao.markDone(videoId, saved.toString(), size)
                saveArtwork(videoId, entity.thumbnailUrl, dir)
                onProgress(size, size)
                return@withContext
            }
        }

        val output = File(dir, "$videoId.${plan.container.extension}")
        output.delete()
        if (videoPart == null) {
            if (!audioPart.renameTo(output)) throw IOException("Couldn't move ${audioPart.name}")
        } else {
            val muxing = File(dir, "$videoId.mux.part")
            muxing.delete()
            Muxer.mux(videoPart, audioPart, muxing, plan.container)
            if (!muxing.renameTo(output)) throw IOException("Couldn't move ${muxing.name}")
            videoPart.delete()
            audioPart.delete()
        }
        dao.markDone(videoId, output.absolutePath, output.length())
        saveArtwork(videoId, entity.thumbnailUrl, dir)
        onProgress(output.length(), output.length())
    }

    /** Saves a song from a free catalogue that has it better than YouTube. False: it doesn't, or it couldn't be had. */
    private suspend fun saveFromElsewhere(entity: DownloadEntity, onProgress: suspend (Long, Long?) -> Unit): Boolean {
        if (preferences.preferences.first().downloadQuality != AudioQuality.MAX) return false
        val videoId = entity.videoId
        val track = free.find(videoId, entity.title, entity.channelName, entity.durationSeconds?.toInt(), toSave = true) ?: return false
        val container = if (track.quality == FreeQuality.MP3_320) Container.MP3 else Container.FLAC
        val dir = DefaultDownloadManager.downloadsDir(context)
        val part = File(dir, "$videoId.${container.extension}.part")
        var downloaded = 0L
        var lastReport = 0L
        dao.updateProgress(videoId, DownloadState.RUNNING.name, 0, null)
        try {
            downloader.download(track.url, null, part) { bytes ->
                downloaded += bytes
                val now = System.currentTimeMillis()
                if (now - lastReport >= PROGRESS_INTERVAL_MS) {
                    lastReport = now
                    dao.updateProgress(videoId, DownloadState.RUNNING.name, downloaded, null)
                    onProgress(downloaded, null)
                }
            }
        } catch (e: IOException) {
            android.util.Log.w(TAG, "No copy of $videoId from ${track.source}: $e")
            part.delete()
            return false
        }
        val size = part.length()
        val saved = songs.save(part, container, entity.title, entity.channelName, entity.album, dao.get(videoId)?.folder)
        if (saved != null) {
            part.delete()
            dao.markDone(videoId, saved.toString(), size)
        } else {
            val output = File(dir, "$videoId.${container.extension}")
            output.delete()
            if (!part.renameTo(output)) throw IOException("Couldn't move ${part.name}")
            dao.markDone(videoId, output.absolutePath, size)
        }
        saveArtwork(videoId, entity.thumbnailUrl, dir)
        onProgress(size, size)
        return true
    }

    /** Keeps the cover next to the file so it shows offline. Best effort: a missing cover is fine. */
    private suspend fun saveArtwork(videoId: String, url: String?, dir: File) {
        if (url == null || !url.startsWith("http")) return
        val file = File(dir, "$videoId.jpg")
        try {
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) return
                val body = response.body ?: return
                val part = File(dir, "$videoId.jpg.part")
                part.outputStream().use { body.byteStream().copyTo(it) }
                if (!part.renameTo(file)) return
            }
            dao.setArtwork(videoId, file.absolutePath)
        } catch (e: IOException) {
            android.util.Log.w(TAG, "No artwork saved for $videoId: $e")
        } catch (e: IllegalArgumentException) {
            android.util.Log.w(TAG, "Bad artwork URL for $videoId: $e")
        }
    }

    suspend fun markRetrying(videoId: String, error: Throwable) {
        val entity = dao.get(videoId) ?: return
        dao.updateProgress(videoId, DownloadState.QUEUED.name, entity.downloadedBytes, entity.totalBytes)
        android.util.Log.w(TAG, "Download of $videoId will retry: $error")
    }

    suspend fun markFailed(videoId: String, error: Throwable) {
        dao.markFailed(videoId, error.message ?: error.javaClass.simpleName)
    }

    private companion object {
        const val PROGRESS_INTERVAL_MS = 500L
        const val TAG = "Downloads"
    }
}
