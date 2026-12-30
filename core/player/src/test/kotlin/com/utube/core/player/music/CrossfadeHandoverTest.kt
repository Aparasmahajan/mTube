package com.utube.core.player.music

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import java.lang.reflect.Proxy
import kotlin.math.abs
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The whole way from one song into the next, with stand-ins for the two players. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class CrossfadeHandoverTest {

    private val songs = listOf("song0000001", "song0000002").map { MusicTrack(videoId = it, title = it, artists = "").toMediaItem() }

    @Test
    fun aSlowStart_stillFades_withoutASkip() = runTest {
        val main = FakePlayer(this, songs)
        // Slower than the takeover would wait for.
        val tail = FakePlayer(this, songs, firstStartMs = 1_500)
        val crossfader = crossfader(main, tail)
        var skipMs: Long? = null
        main.onNext = { skipMs = tail.position() - main.position() }

        start(main, crossfader, at = 180_000)
        advanceTimeBy(13_500)
        assertEquals("not before its time", 0, main.index)
        assertEquals("getting ready isn't heard", 0f, tail.loudest, 0f)

        advanceTimeBy(3_000)
        assertEquals("the next song started early", 1, main.index)
        assertTrue("the old one went on where it was: $skipMs ms off", abs(skipMs!!) <= 60)
        assertTrue("both are heard", tail.isMoving() && crossfader.gain in 0.05f..0.95f)

        advanceTimeBy(8_000)
        assertEquals(1f, crossfader.gain, 0f)
        assertTrue("the helper is done", !tail.isMoving())
        crossfader.onPlayingChanged(false)
    }

    @Test
    fun pausingWhileItGetsReady_leavesNothingSounding() = runTest {
        val main = FakePlayer(this, songs)
        val tail = FakePlayer(this, songs, firstStartMs = 1_500)
        val crossfader = crossfader(main, tail)

        start(main, crossfader, at = 184_000)
        advanceTimeBy(500)
        main.pause()
        crossfader.onPlayingChanged(false)
        advanceTimeBy(5_000)

        assertTrue(!tail.isMoving())
        assertEquals(0, main.index)
        assertEquals(1f, crossfader.gain, 0f)
    }

    private fun TestScope.crossfader(main: FakePlayer, tail: FakePlayer) =
        Crossfader(backgroundScope, main.player, { tail.player }, { 1f }, {}).also { it.seconds = 6 }

    private fun start(main: FakePlayer, crossfader: Crossfader, at: Long) {
        main.seek(at)
        main.play()
        crossfader.onPlayingChanged(true)
    }

    /** As much of a player as the crossfade uses. Songs last 200 s. */
    private class FakePlayer(private val scope: TestScope, private val songs: List<MediaItem>, firstStartMs: Long = 0) {
        var index = 0
        var loudest = 0f
        var onNext: () -> Unit = {}
        private var startMs = firstStartMs
        private var from = 0L
        private var movingSince: Long? = null
        private var state = Player.STATE_READY

        fun position() = (from + (movingSince?.let { (scope.currentTime - it).coerceAtLeast(0) } ?: 0)).coerceAtMost(LENGTH_MS)
        fun isMoving() = movingSince != null && position() < LENGTH_MS
        fun seek(to: Long) {
            from = to
            movingSince = movingSince?.let { scope.currentTime }
        }
        fun play() {
            if (movingSince != null) return
            movingSince = scope.currentTime + startMs
        }
        fun pause() {
            // Started for good once it has been heard.
            if (movingSince?.let { scope.currentTime > it } == true) startMs = 0
            from = position()
            movingSince = null
        }

        val player: ExoPlayer = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(ExoPlayer::class.java)) { _, method, args ->
            when (method.name) {
                "getCurrentPosition" -> position()
                "getDuration" -> LENGTH_MS
                "getCurrentMediaItem" -> songs[index]
                "getMediaItemAt" -> songs[args[0] as Int]
                "getNextMediaItemIndex" -> if (index + 1 < songs.size) index + 1 else C.INDEX_UNSET
                "getPlaybackParameters" -> PlaybackParameters.DEFAULT
                "getPlaybackState" -> if (position() >= LENGTH_MS) Player.STATE_ENDED else state
                "getRepeatMode" -> Player.REPEAT_MODE_OFF
                "getPlaybackSuppressionReason" -> Player.PLAYBACK_SUPPRESSION_REASON_NONE
                "getPauseAtEndOfMediaItems", "getSkipSilenceEnabled" -> false
                "getPlayWhenReady" -> movingSince != null
                "getPlayerError" -> null
                "play" -> play()
                "pause" -> pause()
                "setPlayWhenReady" -> if (args[0] as Boolean) play() else pause()
                "setVolume" -> loudest = maxOf(loudest, args[0] as Float)
                "setMediaItem" -> seek(args[1] as Long)
                "prepare" -> state = Player.STATE_READY
                "stop" -> { pause(); state = Player.STATE_IDLE }
                "seekToNextMediaItem" -> { onNext(); index++; seek(0) }
                "setPlaybackParameters", "setSkipSilenceEnabled", "clearMediaItems", "release" -> Unit
                else -> error("The crossfade isn't expected to use ${method.name}")
            }
        } as ExoPlayer
    }

    private companion object {
        const val LENGTH_MS = 200_000L
    }
}
