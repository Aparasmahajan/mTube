package com.utube.core.player.music

import java.io.File

/** Songs saved on the device. The music player plays these files instead of streaming. */
interface OfflineAudio {
    /** The downloaded audio of [videoId], if it finished and the file is still there. */
    suspend fun file(videoId: String): File?

    /** Every finished song download, newest first (for Android Auto's Downloads tab). */
    suspend fun songs(): List<MusicTrack>
}
