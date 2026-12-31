package com.utube.core.player.music

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Makes the music app's players: they resolve songs by themselves and sound through the equalizer. */
@OptIn(UnstableApi::class)
internal class MusicPlayers @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sources: MusicSourceFactory,
    private val equalizer: SoftwareMusicEqualizer,
) {
    /** The player of the queue. */
    fun main(): ExoPlayer = create(handlesFocus = true)

    /** A helper to [main], which looks after audio focus and headphones for both. */
    fun beside(main: ExoPlayer): ExoPlayer = create(handlesFocus = false).also { it.audioSessionId = main.audioSessionId }

    private fun create(handlesFocus: Boolean): ExoPlayer {
        val processor = equalizer.processor()
        val renderers = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
                DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf(processor))
                    .build()
        }
        return ExoPlayer.Builder(context, renderers)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                handlesFocus,
            )
            .setHandleAudioBecomingNoisy(handlesFocus)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setMediaSourceFactory(sources)
            .build()
            .also {
                // Pictures are downloaded only while they're on screen.
                it.trackSelectionParameters = it.trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                    .build()
            }
    }
}
