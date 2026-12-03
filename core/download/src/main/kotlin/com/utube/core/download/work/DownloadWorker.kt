package com.utube.core.download.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.utube.core.download.DownloadEngine
import com.utube.core.download.R
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.io.IOException
import kotlinx.coroutines.CancellationException

/** Runs one download as a foreground job with a progress notification. */
internal class DownloadWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun engine(): DownloadEngine
    }

    private val notificationId = inputData.getString(KEY_VIDEO_ID).hashCode()

    override suspend fun doWork(): Result {
        val videoId = inputData.getString(KEY_VIDEO_ID) ?: return Result.failure()
        val engine = EntryPointAccessors.fromApplication(applicationContext, Dependencies::class.java).engine()
        val title = engine.title(videoId) ?: return Result.failure()
        ensureChannel()
        runCatching { setForeground(foregroundInfo(title, null, null)) }

        return try {
            engine.run(videoId) { done, total -> runCatching { setForeground(foregroundInfo(title, done, total)) } }
            notifyFinished(title)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            if (runAttemptCount < MAX_ATTEMPTS) {
                engine.markRetrying(videoId, e)
                Result.retry()
            } else {
                engine.markFailed(videoId, e)
                Result.failure()
            }
        } catch (e: Exception) {
            engine.markFailed(videoId, e)
            Result.failure()
        }
    }

    private fun foregroundInfo(title: String, done: Long?, total: Long?): ForegroundInfo {
        val percent = if (done != null && total != null && total > 0) (done * 100 / total).toInt() else null
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(applicationContext.getString(R.string.core_download_downloading))
            .setProgress(100, percent ?: 0, percent == null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                applicationContext.getString(R.string.core_download_cancel),
                WorkManager.getInstance(applicationContext).createCancelPendingIntent(id),
            )
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notificationId, notification)
        }
    }

    @Suppress("MissingPermission") // checked with areNotificationsEnabled()
    private fun notifyFinished(title: String) {
        val manager = NotificationManagerCompat.from(applicationContext)
        if (!manager.areNotificationsEnabled()) return
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText(applicationContext.getString(R.string.core_download_done))
            .setContentIntent(
                applicationContext.packageManager.getLaunchIntentForPackage(applicationContext.packageName)?.let {
                    android.app.PendingIntent.getActivity(applicationContext, 0, it, android.app.PendingIntent.FLAG_IMMUTABLE)
                },
            )
            .setAutoCancel(true)
            .build()
        manager.notify(notificationId + 1, notification)
    }

    private fun ensureChannel() {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, applicationContext.getString(R.string.core_download_channel), NotificationManager.IMPORTANCE_LOW),
            )
        }
    }

    companion object {
        const val KEY_VIDEO_ID = "videoId"
        const val TAG = "download"
        private const val CHANNEL_ID = "downloads"
        private const val MAX_ATTEMPTS = 5
    }
}
