package com.utube.core.player.music

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.utube.core.data.model.EqualizerSettings
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/** Runs a player's sound through [EqualizerDsp], with the [settings] of the moment. */
@OptIn(UnstableApi::class)
internal class EqualizerAudioProcessor(private val settings: () -> EqualizerSettings) : BaseAudioProcessor() {

    private var dsp: EqualizerDsp? = null
    private var samples = FloatArray(0)

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT && inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }
        // Always in the chain, so that it can be switched on in the middle of a song.
        return inputAudioFormat
    }

    override fun onFlush() {
        dsp = if (inputAudioFormat == AudioFormat.NOT_SET) null else EqualizerDsp(inputAudioFormat.sampleRate, inputAudioFormat.channelCount)
    }

    override fun onReset() {
        dsp = null
        samples = FloatArray(0)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val output = replaceOutputBuffer(size)
        val now = settings()
        val dsp = dsp
        if (dsp == null || dsp.isFlat(now)) {
            output.put(inputBuffer)
        } else if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) {
            val count = size / 2
            if (samples.size < count) samples = FloatArray(count)
            for (i in 0 until count) samples[i] = inputBuffer.getShort() / FULL_SCALE
            dsp.process(samples, count / inputAudioFormat.channelCount, now)
            for (i in 0 until count) output.putShort((samples[i] * FULL_SCALE).roundToInt().coerceIn(-32_768, 32_767).toShort())
        } else {
            val count = size / 4
            if (samples.size < count) samples = FloatArray(count)
            for (i in 0 until count) samples[i] = inputBuffer.getFloat()
            dsp.process(samples, count / inputAudioFormat.channelCount, now)
            for (i in 0 until count) output.putFloat(samples[i])
        }
        output.flip()
    }

    private companion object {
        const val FULL_SCALE = 32_768f
    }
}
