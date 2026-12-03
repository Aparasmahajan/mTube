package com.utube.core.player

import androidx.media3.common.Player

/**
 * The player [PlaybackService] publishes as the media session. Each app binds its own: the video
 * app its [PlaybackController], the music app its [com.utube.core.player.music.MusicController].
 */
interface SessionPlayerHost {
    val player: Player

    /** Called when the app is swiped away from recents. */
    fun stop()
}
