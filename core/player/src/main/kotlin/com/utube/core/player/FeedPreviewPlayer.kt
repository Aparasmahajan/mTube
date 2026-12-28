package com.utube.core.player

import android.content.Context
import android.net.ConnectivityManager
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import com.utube.core.extractor.model.ResolvedVideo
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * Plays the video a feed rests on, without sound. The sound isn't even downloaded, and whatever
 * else is playing on the phone goes on.
 *
 * Main thread only. Call [release] when the feed leaves the screen, to free the video decoder.
 */
interface FeedPreviewPlayer {
    /** The preview stopped working; there's no retrying, the thumbnail does. */
    var onError: (() -> Unit)?

    /** On mobile data, or another network that counts what's used. */
    fun isNetworkMetered(): Boolean

    /**
     * Plays [video] from its start, in place of the one before, on loop.
     *
     * @throws com.utube.core.extractor.ExtractorException.NoPlayableStreams if it can't be played.
     */
    fun play(video: ResolvedVideo): Player

    fun stop()

    fun release()
}

@OptIn(UnstableApi::class)
internal class ExoFeedPreviewPlayer @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mediaSources: MediaSourceFactory,
) : FeedPreviewPlayer {

    override var onError: (() -> Unit)? = null

    private var player: ExoPlayer? = null

    override fun isNetworkMetered(): Boolean =
        runCatching { context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered }.getOrNull() ?: true

    override fun play(video: ResolvedVideo): Player {
        val source = mediaSources.create(video)
        val player = player ?: create().also { player = it }
        player.setMediaSource(source)
        player.prepare()
        player.play()
        return player
    }

    override fun stop() {
        player?.run {
            stop()
            clearMediaItems()
        }
    }

    override fun release() {
        player?.release()
        player = null
    }

    private fun create(): ExoPlayer {
        val player = ExoPlayer.Builder(context)
            .setLoadControl(
                // It's often scrolled away soon: don't load far ahead.
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(
                        /* minBufferMs = */ 8_000,
                        /* maxBufferMs = */ 15_000,
                        /* bufferForPlaybackMs = */ 500,
                        /* bufferForPlaybackAfterRebufferMs = */ 1_500,
                    )
                    .build(),
            )
            .build()
        player.volume = 0f
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
            .setMaxVideoSize(MAX_WIDTH, MAX_HEIGHT)
            .build()
        player.repeatMode = Player.REPEAT_MODE_ONE
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                onError?.invoke()
            }
        })
        return player
    }

    private companion object {
        /** 480p is plenty for a card. */
        const val MAX_WIDTH = 854
        const val MAX_HEIGHT = 480
    }
}
