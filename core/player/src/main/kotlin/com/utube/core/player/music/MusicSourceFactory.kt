package com.utube.core.player.music

import android.content.Context
import android.net.ConnectivityManager
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import com.utube.core.data.model.AudioQuality
import com.utube.core.data.music.FreeMusicFinder
import com.utube.core.data.repository.UserPreferencesRepository
import com.utube.core.extractor.VideoExtractor
import com.utube.core.extractor.model.ResolvedVideo
import com.utube.core.integrations.FreeTrack
import com.utube.core.player.MediaSourceFactory
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Gives every music queue entry a [ResolvingMediaSource] that plays only its audio, from a download when there is one. */
@OptIn(UnstableApi::class)
@Singleton
internal class MusicSourceFactory @Inject constructor(
    @ApplicationContext private val context: Context,
    private val videos: VideoExtractor,
    private val sources: MediaSourceFactory,
    private val offline: OfflineAudio,
    private val preferences: UserPreferencesRepository,
    private val cache: SongCache,
    private val free: FreeMusicFinder,
) : MediaSource.Factory {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Reads downloaded files from local storage. */
    private val files by lazy { ProgressiveMediaSource.Factory(DefaultDataSource.Factory(context)) }

    override fun createMediaSource(mediaItem: MediaItem): MediaSource =
        ResolvingMediaSource(mediaItem, scope) { item ->
            item.toTrack().pictureId?.let { pictureId -> withPicture(pictureId, item)?.let { return@ResolvingMediaSource it } }
            // A downloaded song plays from its file, so it works offline and saves data.
            offline.uri(item.mediaId)?.let { saved -> files.createMediaSource(item.buildUpon().setUri(saved).build()) }
                ?: streamed(item)
        }

    /** Where songs that aren't YouTube's come from, by id. */
    private val origins = ConcurrentHashMap<String, FreeTrack>()

    /** The free catalogue that [videoId] was last played from, or null. */
    fun origin(videoId: String): FreeTrack? = origins[videoId]

    /** Both places are asked at once, so that looking elsewhere costs no time when there's nothing. */
    private suspend fun streamed(item: MediaItem): MediaSource = coroutineScope {
        val quality = streamingQuality()
        val track = item.toTrack()
        val elsewhere = async {
            // Files this large only where the best quality is wanted.
            if (quality != AudioQuality.MAX) return@async null
            withTimeoutOrNull(ELSEWHERE_MS) { free.find(track.videoId, track.title, track.artists, track.durationSeconds) }
        }
        val youTube = async { attempt { resolveWithRetry(item.mediaId) } }
        val found = elsewhere.await()
        if (found != null) {
            youTube.cancel()
            origins[item.mediaId] = found
            sources.createFile(found.url, item, cache.takeIf { found.canSave })
        } else {
            origins.remove(item.mediaId)
            sources.createAudioOnly(youTube.await().getOrThrow(), item, quality, cache)
        }
    }

    /** What went wrong is only of interest if the other place has nothing either. */
    private suspend fun <T> attempt(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    /** The music video, or null when it won't load: the song still plays without it. */
    private suspend fun withPicture(videoId: String, item: MediaItem): MediaSource? = try {
        sources.create(resolveWithRetry(videoId), item)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("MusicSource", "No picture for ${item.mediaId}", e)
        null
    }

    /** The quality setting for the network in use: Wi-Fi (unmetered) or mobile data. */
    private suspend fun streamingQuality() = preferences.preferences.first().let { prefs ->
        val metered = runCatching { context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered }
            .getOrNull() ?: true
        if (metered) prefs.audioQualityMobile else prefs.audioQualityWifi
    }

    /** Streams looked up a short while ago, for going back to a song and for the crossfade's second look at one. */
    private val resolved = ConcurrentHashMap<String, Pair<Long, ResolvedVideo>>()

    /** A file from elsewhere didn't play: YouTube's is next. False when it was YouTube's. */
    fun giveUpElsewhere(videoId: String): Boolean = origins.remove(videoId) != null && free.giveUp(videoId)

    /** What's known about [videoId] doesn't work any more: the next look is a fresh one. */
    fun forget(videoId: String) {
        resolved.remove(videoId)
    }

    private suspend fun resolveWithRetry(videoId: String): ResolvedVideo {
        val now = System.currentTimeMillis()
        resolved.values.removeAll { (at, _) -> now - at !in 0..KEPT_MS }
        return resolved[videoId]?.second ?: lookUp(videoId).also { resolved[videoId] = now to it }
    }

    /** One retry: extraction fails now and then on a transient YouTube hiccup. */
    private suspend fun lookUp(videoId: String) = try {
        videos.getVideo(videoId)
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        delay(RETRY_DELAY_MS)
        videos.getVideo(videoId)
    }

    override fun setDrmSessionManagerProvider(drmSessionManagerProvider: DrmSessionManagerProvider): MediaSource.Factory = this

    override fun setLoadErrorHandlingPolicy(loadErrorHandlingPolicy: LoadErrorHandlingPolicy): MediaSource.Factory = this

    override fun getSupportedTypes(): IntArray = intArrayOf(C.CONTENT_TYPE_OTHER)

    private companion object {
        const val RETRY_DELAY_MS = 1_000L

        /** Waiting longer for a better file isn't worth it. */
        const val ELSEWHERE_MS = 5_000L

        /** Well before the streams' addresses run out, after about 6 hours. */
        const val KEPT_MS = 30 * 60_000L
    }
}
