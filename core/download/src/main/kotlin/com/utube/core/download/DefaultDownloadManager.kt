package com.utube.core.download

import android.content.Context
import android.os.Environment
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.utube.core.data.repository.UserPreferencesRepository
import com.utube.core.download.db.DownloadDao
import com.utube.core.download.db.toEntity
import com.utube.core.download.work.DownloadWorker
import com.utube.core.extractor.model.ResolvedVideo
import com.utube.core.player.music.MusicTrack
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

@Singleton
internal class DefaultDownloadManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: DownloadDao,
    private val preferences: UserPreferencesRepository,
) : DownloadManager {

    private val workManager: WorkManager get() = WorkManager.getInstance(context)

    override val downloads: Flow<List<Download>> = dao.observeAll().map { list -> list.map { it.toModel() } }

    override fun observe(videoId: String): Flow<Download?> = dao.observe(videoId).map { it?.toModel() }

    override suspend fun completed(videoId: String): Download? {
        val download = dao.get(videoId)?.toModel() ?: return null
        if (download.state != DownloadState.DONE) return null
        val exists = withContext(Dispatchers.IO) { download.filePath?.let { File(it).exists() } == true }
        return download.takeIf { exists }
    }

    override fun options(video: ResolvedVideo): List<DownloadOption> = FormatSelection.options(video.streams)

    override suspend fun start(video: ResolvedVideo, option: DownloadOption) {
        val details = video.details
        delete(details.id)
        dao.upsert(
            Download(
                videoId = details.id,
                title = details.title,
                channelName = details.channel.name,
                thumbnailUrl = details.thumbnails.filter { it.width in 1..800 }.maxByOrNull { it.width }?.url
                    ?: details.thumbnails.firstOrNull()?.url,
                durationSeconds = details.durationSeconds,
                qualityLabel = option.label,
                height = option.height,
                state = DownloadState.QUEUED,
                downloadedBytes = 0,
                totalBytes = option.sizeBytes,
                filePath = null,
                createdAt = System.currentTimeMillis(),
                error = null,
            ).toEntity(),
        )
        enqueue(details.id)
    }

    override suspend fun startSong(track: MusicTrack) {
        val existing = dao.get(track.videoId)?.toModel()
        when (existing?.state) {
            DownloadState.DONE, DownloadState.QUEUED, DownloadState.RUNNING -> return
            DownloadState.FAILED -> return retry(track.videoId)
            null -> Unit
        }
        dao.upsert(
            Download(
                videoId = track.videoId,
                title = track.title,
                channelName = track.artists,
                thumbnailUrl = track.artworkUrl,
                durationSeconds = track.durationSeconds?.toLong(),
                qualityLabel = FormatSelection.SONG_LABEL,
                height = null,
                state = DownloadState.QUEUED,
                downloadedBytes = 0,
                totalBytes = null,
                filePath = null,
                createdAt = System.currentTimeMillis(),
                error = null,
                album = track.album,
                artistId = track.artistId,
                albumId = track.albumId,
            ).toEntity(),
        )
        enqueue(track.videoId)
    }

    override suspend fun retry(videoId: String) {
        val entity = dao.get(videoId) ?: return
        dao.updateProgress(videoId, DownloadState.QUEUED.name, entity.downloadedBytes, entity.totalBytes)
        enqueue(videoId)
    }

    override suspend fun delete(videoId: String) {
        workManager.cancelUniqueWork(workName(videoId))
        val entity = dao.get(videoId)
        withContext(Dispatchers.IO) {
            entity?.filePath?.let { File(it).delete() }
            downloadsDir(context).listFiles { file -> file.name.startsWith("$videoId.") }?.forEach { it.delete() }
        }
        dao.delete(videoId)
    }

    private suspend fun enqueue(videoId: String) {
        val network = if (preferences.preferences.first().downloadOnWifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workDataOf(DownloadWorker.KEY_VIDEO_ID to videoId))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .addTag(DownloadWorker.TAG)
            .build()
        workManager.enqueueUniqueWork(workName(videoId), ExistingWorkPolicy.REPLACE, request)
    }

    companion object {
        internal fun workName(videoId: String) = "download-$videoId"

        /** App-specific storage: no permission needed, removed with the app. */
        internal fun downloadsDir(context: Context): File {
            val base = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir
            return File(base, "downloads").apply { mkdirs() }
        }
    }
}
