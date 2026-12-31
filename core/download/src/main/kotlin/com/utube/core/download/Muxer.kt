package com.utube.core.download

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import androidx.annotation.RequiresApi
import java.io.File
import java.nio.ByteBuffer

/**
 * Joins a video-only and an audio-only file into one playable file with the platform muxer, or repacks audio alone.
 * Samples are written in timestamp order across both tracks so the output is interleaved.
 */
internal object Muxer {

    fun mux(video: File, audio: File, output: File, container: Container) {
        val format = when (container) {
            Container.MP4 -> MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
            Container.WEBM -> MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM
            else -> error("$container isn't a video container")
        }
        write(listOf(Source(video, "video/"), Source(audio, "audio/")), output, format)
    }

    /** Puts the sound of [audio] into a file any player can open: M4A for AAC, Ogg for Opus. */
    @RequiresApi(Build.VERSION_CODES.Q)
    fun repackAudio(audio: File, output: File, container: Container) {
        val format = if (container == Container.M4A) MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4 else MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG
        write(listOf(Source(audio, "audio/")), output, format)
    }

    private fun write(sources: List<Source>, output: File, format: Int) {
        val muxer = MediaMuxer(output.absolutePath, format)
        try {
            sources.forEach { it.track = muxer.addTrack(it.format) }
            muxer.start()
            val buffer = ByteBuffer.allocate(sources.maxOf { it.maxSampleSize })
            val info = MediaCodec.BufferInfo()
            while (true) {
                val next = sources.filter { !it.done }.minByOrNull { it.extractor.sampleTime } ?: break
                buffer.clear()
                val size = next.extractor.readSampleData(buffer, 0)
                if (size < 0) {
                    next.done = true
                    continue
                }
                info.set(0, size, next.extractor.sampleTime, next.flags())
                muxer.writeSampleData(next.track, buffer, info)
                if (!next.extractor.advance()) next.done = true
            }
            muxer.stop()
        } finally {
            muxer.release()
            sources.forEach { it.extractor.release() }
        }
    }

    private class Source(file: File, mimePrefix: String) {
        val extractor = MediaExtractor().apply { setDataSource(file.absolutePath) }
        val format: MediaFormat
        var track = -1
        var done = false

        init {
            val index = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith(mimePrefix)
            } ?: error("No $mimePrefix track in ${file.name}")
            extractor.selectTrack(index)
            format = extractor.getTrackFormat(index)
        }

        val maxSampleSize: Int
            get() = if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                maxOf(format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE), MIN_BUFFER)
            } else {
                DEFAULT_BUFFER
            }

        fun flags(): Int =
            if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
    }

    private const val MIN_BUFFER = 256 * 1024
    private const val DEFAULT_BUFFER = 4 * 1024 * 1024
}
