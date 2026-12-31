package com.utube.core.player.music

import android.content.Context
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.annotation.StringRes
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.SessionCommand
import com.utube.core.data.repository.MusicLibraryRepository
import com.utube.core.player.R
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * The buttons beside play and skip in the notification, on the lock screen and in Android Auto: like,
 * dislike, shuffle, repeat, radio and speed. Phones show the first two; the car shows them all, and has
 * no room for more.
 */
@OptIn(UnstableApi::class)
internal class MusicSessionButtons @Inject constructor(
    @ApplicationContext private val context: Context,
    private val controller: MusicController,
    private val library: MusicLibraryRepository,
) {
    private data class Shown(val isLiked: Boolean, val isDisliked: Boolean, val shuffle: Boolean, val repeat: RepeatMode, val speed: Float)

    /** The buttons as they should look now. None while nothing is queued. */
    val layout: Flow<List<CommandButton>> =
        combine(controller.state, library.likedIds, library.dislikedIds) { state, liked, disliked ->
            state.current?.let { Shown(it.videoId in liked, it.videoId in disliked, state.shuffle, state.repeat, state.speed) }
        }.distinctUntilChanged().map { it?.let(::buttons).orEmpty() }

    private fun buttons(shown: Shown) = listOf(
        if (shown.isLiked) {
            button(LIKE, CommandButton.ICON_THUMB_UP_FILLED, R.string.core_player_button_unlike)
        } else {
            button(LIKE, CommandButton.ICON_THUMB_UP_UNFILLED, R.string.core_player_button_like)
        },
        if (shown.isDisliked) {
            button(DISLIKE, CommandButton.ICON_THUMB_DOWN_FILLED, R.string.core_player_button_undislike)
        } else {
            button(DISLIKE, CommandButton.ICON_THUMB_DOWN_UNFILLED, R.string.core_player_button_dislike)
        },
        if (shown.shuffle) {
            button(SHUFFLE, CommandButton.ICON_SHUFFLE_ON, R.string.core_player_button_shuffle_off)
        } else {
            button(SHUFFLE, CommandButton.ICON_SHUFFLE_OFF, R.string.core_player_button_shuffle_on)
        },
        button(
            REPEAT,
            when (shown.repeat) {
                RepeatMode.OFF -> CommandButton.ICON_REPEAT_OFF
                RepeatMode.ALL -> CommandButton.ICON_REPEAT_ALL
                RepeatMode.ONE -> CommandButton.ICON_REPEAT_ONE
            },
            R.string.core_player_button_repeat,
        ),
        button(RADIO, CommandButton.ICON_RADIO, R.string.core_player_button_radio),
        // The icon says how fast; a speed set on the phone may be one without its own.
        button(SPEED, SPEEDS[shown.speed] ?: CommandButton.ICON_PLAYBACK_SPEED, R.string.core_player_button_speed),
    )

    private fun button(action: String, icon: Int, @StringRes label: Int) = CommandButton.Builder(icon)
        .setSessionCommand(SessionCommand(action, Bundle.EMPTY))
        .setDisplayName(context.getString(label))
        .build()

    /** Does what a button says. False: not one of these. */
    suspend fun press(action: String): Boolean {
        when (action) {
            LIKE -> controller.toggleCurrentLike(library)
            DISLIKE -> controller.toggleCurrentDislike(library)
            SHUFFLE -> controller.toggleShuffle()
            REPEAT -> controller.cycleRepeat()
            RADIO -> controller.state.value.current?.let(controller::startRadio)
            SPEED -> controller.state.value.speed.let { now -> controller.setSpeed(SPEEDS.keys.firstOrNull { it > now } ?: SPEEDS.keys.first()) }
            else -> return false
        }
        return true
    }

    companion object {
        const val LIKE = "com.utube.music.LIKE"
        const val DISLIKE = "com.utube.music.DISLIKE"
        const val SHUFFLE = "com.utube.music.SHUFFLE"
        const val REPEAT = "com.utube.music.REPEAT"
        const val RADIO = "com.utube.music.RADIO"
        const val SPEED = "com.utube.music.SPEED"

        /** One after another, slowest first: a car has no sheet to pick one from. */
        private val SPEEDS = linkedMapOf(
            0.8f to CommandButton.ICON_PLAYBACK_SPEED_0_8,
            1f to CommandButton.ICON_PLAYBACK_SPEED_1_0,
            1.2f to CommandButton.ICON_PLAYBACK_SPEED_1_2,
            1.5f to CommandButton.ICON_PLAYBACK_SPEED_1_5,
            2f to CommandButton.ICON_PLAYBACK_SPEED_2_0,
        )
        val COMMANDS = listOf(LIKE, DISLIKE, SHUFFLE, REPEAT, RADIO, SPEED).map { SessionCommand(it, Bundle.EMPTY) }
    }
}
