package com.utube.core.player.music

import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi

@OptIn(UnstableApi::class)
internal fun Format.toAudioInfo(): AudioInfo? {
    val codec = when (sampleMimeType) {
        MimeTypes.AUDIO_OPUS -> "Opus"
        MimeTypes.AUDIO_AAC -> "AAC"
        MimeTypes.AUDIO_FLAC -> "FLAC"
        MimeTypes.AUDIO_MPEG -> "MP3"
        else -> return null
    }
    return AudioInfo(codec, bitrate.takeIf { it > 0 }?.let { (it + 500) / 1_000 })
}
