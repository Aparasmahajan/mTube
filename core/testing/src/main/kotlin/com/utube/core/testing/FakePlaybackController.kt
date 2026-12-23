package com.utube.core.testing

import androidx.media3.common.Player
import com.utube.core.extractor.model.ResolvedVideo
import com.utube.core.player.NowPlaying
import com.utube.core.player.PlaybackController
import com.utube.core.player.PlaybackFailure
import com.utube.core.player.QualityState
import com.utube.core.player.SkipEvent
import com.utube.core.player.SkipRange
import com.utube.core.player.SleepTimer
import com.utube.core.player.VideoQuality
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow

class FakePlaybackController : PlaybackController {
    override val player: Player get() = error("No real player in unit tests")
    override val currentVideoId = MutableStateFlow<String?>(null)
    override val nowPlaying = MutableStateFlow<NowPlaying?>(null)
    override val quality = MutableStateFlow(QualityState())
    override val errors = MutableSharedFlow<PlaybackFailure>(extraBufferCapacity = 8)
    override val skips = MutableSharedFlow<SkipEvent>(extraBufferCapacity = 8)

    data class PlayCall(val videoId: String, val startPositionMs: Long, val playWhenReady: Boolean)

    val playCalls = mutableListOf<PlayCall>()
    val skipRanges = mutableMapOf<String, List<SkipRange>>()
    var positionMs = 0L
    var isPaused = false
    var playError: Throwable? = null

    override fun play(video: ResolvedVideo, startPositionMs: Long, playWhenReady: Boolean) {
        playError?.let { throw it }
        playCalls += PlayCall(video.details.id, startPositionMs, playWhenReady)
        currentVideoId.value = video.details.id
        nowPlaying.value = NowPlaying(video.details.id, video.details.title, video.details.channel.name, video.details.thumbnails)
        positionMs = startPositionMs
        isPaused = !playWhenReady
    }

    val filePlays = mutableListOf<Pair<String, String>>()

    override fun playFile(nowPlaying: NowPlaying, path: String, startPositionMs: Long) {
        filePlays += nowPlaying.videoId to path
        playCalls += PlayCall(nowPlaying.videoId, startPositionMs, true)
        currentVideoId.value = nowPlaying.videoId
        this.nowPlaying.value = nowPlaying
        positionMs = startPositionMs
        isPaused = false
    }

    override val speed = MutableStateFlow(1f)

    override fun setSpeed(speed: Float) {
        this.speed.value = speed
    }

    override fun setQuality(quality: VideoQuality?) {
        this.quality.value = this.quality.value.copy(selected = quality)
    }

    override fun setSkipRanges(videoId: String, ranges: List<SkipRange>) {
        skipRanges[videoId] = ranges
    }

    override val ended = MutableSharedFlow<String>(extraBufferCapacity = 8)
    override val sleepTimer = MutableStateFlow<SleepTimer?>(null)

    override fun setSleepTimer(timer: SleepTimer?) {
        sleepTimer.value = timer
    }

    override fun currentPositionMs(): Long = positionMs

    override fun pause() {
        isPaused = true
    }

    override fun stop() {
        currentVideoId.value = null
        nowPlaying.value = null
    }
}
