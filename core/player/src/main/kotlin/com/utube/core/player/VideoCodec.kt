package com.utube.core.player

/** Video codecs YouTube serves as adaptive streams. */
internal enum class VideoCodec(val mimeType: String) {
    AV1("video/av01"),
    VP9("video/x-vnd.on2.vp9"),
    AVC("video/avc"),
    ;

    companion object {
        /** Maps an RFC 6381 codec string ("avc1.64002A", "vp9", "vp09.00…", "av01.0.08M.08"). */
        fun of(codecs: String?): VideoCodec? {
            val codec = codecs?.lowercase() ?: return null
            return when {
                codec.startsWith("av01") -> AV1
                codec.startsWith("vp9") || codec.startsWith("vp09") -> VP9
                codec.startsWith("avc1") || codec.startsWith("avc3") -> AVC
                else -> null
            }
        }
    }
}

internal fun interface CodecSupport {
    fun hasHardwareDecoder(codec: VideoCodec): Boolean
}
