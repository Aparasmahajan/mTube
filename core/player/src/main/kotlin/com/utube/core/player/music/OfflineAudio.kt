package com.utube.core.player.music

import java.io.File

/** Songs saved on the device. The music player plays these files instead of streaming. */
interface OfflineAudio {
    /** The downloaded audio of [videoId], if it finished and the file is still there. */
    suspend fun file(videoId: String): File?
}
