package com.utube.core.testing

import androidx.media3.common.Player
import com.utube.core.extractor.model.ResolvedVideo
import com.utube.core.player.FeedPreviewPlayer

class FakeFeedPreviewPlayer : FeedPreviewPlayer {
    override var onError: (() -> Unit)? = null
    var metered = false
    var playing: String? = null
    var releases = 0

    override fun isNetworkMetered() = metered

    override fun play(video: ResolvedVideo): Player {
        playing = video.details.id
        return idlePlayer()
    }

    override fun stop() {
        playing = null
    }

    override fun release() {
        playing = null
        releases++
    }
}
