package com.utube.core.player.music

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import com.utube.core.extractor.VideoExtractor
import com.utube.core.player.MediaSourceFactory
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay

/** Gives every music queue entry a [ResolvingMediaSource] that plays only its audio, from a download when there is one. */
@OptIn(UnstableApi::class)
internal class MusicSourceFactory @Inject constructor(
    @ApplicationContext private val context: Context,
    private val videos: VideoExtractor,
    private val sources: MediaSourceFactory,
    private val offline: OfflineAudio,
) : MediaSource.Factory {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Reads downloaded files from local storage. */
    private val files by lazy { ProgressiveMediaSource.Factory(DefaultDataSource.Factory(context)) }

    override fun createMediaSource(mediaItem: MediaItem): MediaSource =
        ResolvingMediaSource(mediaItem, scope) { item ->
            // A downloaded song plays from its file, so it works offline and saves data.
            offline.file(item.mediaId)?.let { file -> files.createMediaSource(item.buildUpon().setUri(Uri.fromFile(file)).build()) }
                ?: sources.createAudioOnly(resolveWithRetry(item.mediaId), item)
        }

    /** One retry: extraction fails now and then on a transient YouTube hiccup. */
    private suspend fun resolveWithRetry(videoId: String) = try {
        videos.getVideo(videoId)
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        delay(RETRY_DELAY_MS)
        videos.getVideo(videoId)
    }

    override fun setDrmSessionManagerProvider(drmSessionManagerProvider: DrmSessionManagerProvider): MediaSource.Factory = this

    override fun setLoadErrorHandlingPolicy(loadErrorHandlingPolicy: LoadErrorHandlingPolicy): MediaSource.Factory = this

    override fun getSupportedTypes(): IntArray = intArrayOf(C.CONTENT_TYPE_OTHER)

    private companion object {
        const val RETRY_DELAY_MS = 1_000L
    }
}
