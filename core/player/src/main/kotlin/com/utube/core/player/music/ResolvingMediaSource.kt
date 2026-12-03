package com.utube.core.player.music

import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.source.CompositeMediaSource
import androidx.media3.exoplayer.source.MediaPeriod
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.Allocator
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * A queue entry whose real source (stream URLs, DASH manifest) is looked up only when ExoPlayer
 * prepares it.
 *
 * With ExoPlayer's default lazy preparation, playlist entries are prepared only once a period is
 * needed: the playing song and the one buffered next. So a 50-song radio resolves streams two at
 * a time, and URLs (which expire after hours) are fresh when a song starts. Releasing the source
 * drops the resolved child; preparing it again resolves again.
 */
@OptIn(UnstableApi::class)
internal class ResolvingMediaSource(
    private val mediaItem: MediaItem,
    private val scope: CoroutineScope,
    private val resolve: suspend (MediaItem) -> MediaSource,
) : CompositeMediaSource<Unit>() {

    private var child: MediaSource? = null
    private var error: IOException? = null
    private var job: Job? = null

    /** Identifies the current preparation; a result arriving after release is dropped. */
    private var handler: Handler? = null

    override fun getMediaItem(): MediaItem = mediaItem

    override fun prepareSourceInternal(mediaTransferListener: TransferListener?) {
        super.prepareSourceInternal(mediaTransferListener)
        val handler = Util.createHandlerForCurrentLooper()
        this.handler = handler
        job = scope.launch {
            val result = try {
                Result.success(resolve(mediaItem))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            handler.post {
                if (this@ResolvingMediaSource.handler !== handler) return@post
                result.fold(
                    onSuccess = { source ->
                        child = source
                        prepareChildSource(Unit, source)
                    },
                    onFailure = { error = IOException("Couldn't load ${mediaItem.mediaId}: ${it.message}", it) },
                )
            }
        }
    }

    override fun maybeThrowSourceInfoRefreshError() {
        error?.let { throw it }
        super.maybeThrowSourceInfoRefreshError()
    }

    override fun onChildSourceInfoRefreshed(childSourceId: Unit?, mediaSource: MediaSource, newTimeline: Timeline) {
        refreshSourceInfo(newTimeline)
    }

    override fun createPeriod(id: MediaSource.MediaPeriodId, allocator: Allocator, startPositionUs: Long): MediaPeriod =
        checkNotNull(child) { "Period requested before the source was resolved" }.createPeriod(id, allocator, startPositionUs)

    override fun releasePeriod(mediaPeriod: MediaPeriod) {
        child?.releasePeriod(mediaPeriod)
    }

    override fun releaseSourceInternal() {
        job?.cancel()
        job = null
        handler = null
        child = null
        error = null
        super.releaseSourceInternal()
    }
}
