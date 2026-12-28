package com.utube.core.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ClippingMediaSource
import com.utube.core.extractor.model.ResolvedVideo
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * Players for the Shorts pager: the Short on screen and the next one each have their own, so the
 * next is already loaded, with its first frame up, when it's swiped to. Separate from the app's
 * main player, which keeps its video (paused) meanwhile.
 *
 * Main thread only. Call [release] when the Shorts leave the screen, to free the video decoders.
 */
interface ShortsPlayers {
    /** A Short's streams stopped working (often expired links). */
    var onError: ((videoId: String) -> Unit)?

    /** How fast they play (1 = normal), those loaded already too. */
    var speed: Float

    /** The player holding [videoId], if it's loaded. */
    fun playerFor(videoId: String): Player?

    /**
     * Loads [video], paused at its start, and returns its player. Takes over a player whose Short
     * isn't in [keep]. With [part] (milliseconds), only that part of the video plays.
     *
     * @throws com.utube.core.extractor.ExtractorException.NoPlayableStreams if it can't be played.
     */
    fun prepare(video: ResolvedVideo, keep: Set<String>, part: LongRange? = null): Player

    /** Plays [videoId] on loop and stops the others, back at their start. */
    fun play(videoId: String)

    fun release()
}

@OptIn(UnstableApi::class)
internal class ExoShortsPlayers @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mediaSources: MediaSourceFactory,
) : ShortsPlayers {

    private class Slot(val player: ExoPlayer) {
        var videoId: String? = null
    }

    override var onError: ((videoId: String) -> Unit)? = null

    private val slots = mutableListOf<Slot>()

    override var speed: Float = 1f
        set(value) {
            field = value
            slots.forEach { it.player.setPlaybackSpeed(value) }
        }

    override fun playerFor(videoId: String): Player? = slots.firstOrNull { it.videoId == videoId }?.player

    override fun prepare(video: ResolvedVideo, keep: Set<String>, part: LongRange?): Player {
        val source = mediaSources.create(video).let { whole ->
            if (part == null) whole else ClippingMediaSource(whole, part.first * 1_000, part.last * 1_000)
        }
        val id = video.details.id
        val slot = slots.firstOrNull { it.videoId == id }
            ?: (if (slots.size < MAX_PLAYERS) newSlot() else null)
            ?: slots.firstOrNull { it.videoId !in keep }
            ?: slots.first()
        slot.videoId = id
        slot.player.playWhenReady = false
        slot.player.setPlaybackSpeed(speed)
        slot.player.setMediaSource(source)
        slot.player.prepare()
        return slot.player
    }

    override fun play(videoId: String) {
        slots.forEach { slot ->
            if (slot.videoId == videoId) {
                slot.player.play()
            } else if (slot.player.playWhenReady) {
                slot.player.pause()
                slot.player.seekTo(0)
            }
        }
    }

    override fun release() {
        slots.forEach { it.player.release() }
        slots.clear()
    }

    private fun newSlot(): Slot {
        val player = ExoPlayer.Builder(context)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            // Shorts are short: start at once, and don't download far into ones that get skipped.
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(
                        /* minBufferMs = */ 10_000,
                        /* maxBufferMs = */ 20_000,
                        /* bufferForPlaybackMs = */ 500,
                        /* bufferForPlaybackAfterRebufferMs = */ 1_500,
                    )
                    .build(),
            )
            .build()
        player.repeatMode = Player.REPEAT_MODE_ONE
        val slot = Slot(player)
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                slot.videoId?.let { onError?.invoke(it) }
            }
        })
        slots += slot
        return slot
    }

    private companion object {
        /** The one on screen and the next. Phones have only a few hardware video decoders. */
        const val MAX_PLAYERS = 2
    }
}
