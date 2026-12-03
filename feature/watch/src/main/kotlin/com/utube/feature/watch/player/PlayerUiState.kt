package com.utube.feature.watch.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** Snapshot-state mirror of the player, for the Compose controls. */
@Stable
internal class PlayerUiState {
    var isPlaying by mutableStateOf(false)
    var isBuffering by mutableStateOf(false)
    var isEnded by mutableStateOf(false)
    var isLive by mutableStateOf(false)
    var error by mutableStateOf<PlaybackException?>(null)
    var positionMs by mutableLongStateOf(0L)
    var bufferedMs by mutableLongStateOf(0L)
    var durationMs by mutableLongStateOf(0L)
    var videoWidth by mutableIntStateOf(0)
    var videoHeight by mutableIntStateOf(0)

    /** Playing, or about to (buffering with play requested): what PiP eligibility follows. */
    var wantsToPlay by mutableStateOf(false)

    fun update(player: Player) {
        isPlaying = player.isPlaying
        isBuffering = player.playbackState == Player.STATE_BUFFERING
        isEnded = player.playbackState == Player.STATE_ENDED
        isLive = player.isCurrentMediaItemLive
        error = player.playerError
        positionMs = player.currentPosition.coerceAtLeast(0)
        bufferedMs = player.bufferedPosition.coerceAtLeast(0)
        durationMs = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0
        videoWidth = player.videoSize.width
        videoHeight = player.videoSize.height
        wantsToPlay = player.playWhenReady &&
            (player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_BUFFERING)
    }
}

@Composable
internal fun rememberPlayerUiState(player: Player): PlayerUiState {
    val state = remember(player) { PlayerUiState() }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) = state.update(player)
        }
        player.addListener(listener)
        state.update(player)
        onDispose { player.removeListener(listener) }
    }
    // Position isn't evented; poll it while the controls are on screen.
    LaunchedEffect(player) {
        while (isActive) {
            state.update(player)
            delay(POLL_INTERVAL_MS)
        }
    }
    return state
}

private const val POLL_INTERVAL_MS = 250L
