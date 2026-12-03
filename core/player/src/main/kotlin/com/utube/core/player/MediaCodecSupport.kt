package com.utube.core.player

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** Asks the platform's codec list (through ExoPlayer, which knows the device quirks). */
@Singleton
internal class MediaCodecSupport @Inject constructor() : CodecSupport {

    private val cache = ConcurrentHashMap<VideoCodec, Boolean>()

    @OptIn(UnstableApi::class)
    override fun hasHardwareDecoder(codec: VideoCodec): Boolean = cache.getOrPut(codec) {
        runCatching {
            MediaCodecUtil.getDecoderInfos(codec.mimeType, false, false).any { it.hardwareAccelerated }
        }.getOrDefault(false)
    }
}
