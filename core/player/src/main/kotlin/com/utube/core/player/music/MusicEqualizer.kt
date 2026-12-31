package com.utube.core.player.music

import android.content.Context
import android.content.Intent
import android.media.audiofx.AudioEffect
import com.utube.core.data.model.EqualizerSettings
import com.utube.core.data.repository.UserPreferencesRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch

/** The equalizer's built-in presets: decibels per band of [EqualizerSettings.BANDS_HZ]. */
enum class EqualizerPreset(vararg gains: Float) {
    FLAT(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
    BASS_BOOSTER(5.5f, 4.5f, 3.5f, 2.5f, 1f, 0f, 0f, 0f, 0f, 0f),
    HIGH_BASS_BOOSTER(11f, 10f, 7.5f, 4f, 1f, 0f, 0f, 0f, 0f, 0f),
    BASS_REDUCER(-5.5f, -4.5f, -3.5f, -2.5f, -1f, 0f, 0f, 0f, 0f, 0f),
    TREBLE_BOOSTER(0f, 0f, 0f, 0f, 0f, 1f, 2.5f, 3.5f, 4.5f, 5.5f),
    VOCAL_BOOSTER(-1.5f, -3f, -3f, 1.5f, 3.5f, 3.5f, 3f, 1.5f, 0f, -1.5f),
    ACOUSTIC(5f, 5f, 4f, 1f, 2f, 2f, 3.5f, 4f, 3.5f, 2f),
    CLASSICAL(5f, 4f, 3f, 2.5f, -1.5f, -1.5f, 0f, 2f, 3f, 4f),
    DANCE(3.5f, 6.5f, 5f, 0f, 2f, 3.5f, 5f, 4.5f, 3.5f, 0f),
    ELECTRONIC(4f, 4f, 1f, 0f, -2f, 2f, 1f, 1.5f, 4f, 5f),
    HIP_HOP(5f, 4f, 1.5f, 3f, -1f, -1f, 1.5f, -0.5f, 2f, 3f),
    JAZZ(4f, 3f, 1.5f, 2f, -1.5f, -1.5f, 0f, 1.5f, 3f, 4f),
    LATIN(4.5f, 3f, 0f, 0f, -1.5f, -1.5f, -1.5f, 0f, 3f, 4.5f),
    LOUNGE(-3f, -1.5f, -0.5f, 1.5f, 4f, 2.5f, 0f, -1.5f, 2f, 1f),
    PIANO(3f, 2f, 0f, 2.5f, 3f, 1.5f, 3.5f, 4.5f, 3f, 3.5f),
    POP(-1.5f, -1f, 0f, 2f, 4f, 4f, 2f, 0f, -1f, -1.5f),
    RNB(2.5f, 7f, 5.5f, 1.5f, -2f, -1.5f, 2f, 2.5f, 3f, 4f),
    ROCK(5f, 4f, 3f, 1.5f, -0.5f, -1f, 0.5f, 2.5f, 3.5f, 4.5f),
    SMALL_SPEAKERS(5.5f, 4.5f, 3.5f, 2.5f, 1.5f, 0f, -1.5f, -2.5f, -3.5f, -4.5f),
    SPOKEN_WORD(-3.5f, -0.5f, 0f, 0.5f, 3.5f, 4.5f, 5f, 4.5f, 2.5f, 0f),
    ;

    val gains: List<Float> = gains.toList()
}

/** The music player's equalizer. */
interface MusicEqualizer {
    val state: StateFlow<EqualizerSettings>

    /** Changes take effect at once, and are saved. */
    fun change(block: (EqualizerSettings) -> EqualizerSettings)

    /** Opens the phone's own sound effects (Dolby and the like) for this app's music; not every phone has any. */
    fun systemPanel(): Intent
}

/** Settings for the [EqualizerAudioProcessor] of each player, and the phone's effects on their shared audio session. */
@Singleton
internal class SoftwareMusicEqualizer @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferences: UserPreferencesRepository,
) : MusicEqualizer {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var saveJob: Job? = null
    private var isChanged = false
    private var sessionId = 0

    private val _state = MutableStateFlow(EqualizerSettings())
    override val state: StateFlow<EqualizerSettings> = _state.asStateFlow()

    init {
        scope.launch {
            val saved = preferences.preferences.first().equalizer
            if (!isChanged) _state.value = saved
        }
    }

    fun processor() = EqualizerAudioProcessor { _state.value }

    override fun change(block: (EqualizerSettings) -> EqualizerSettings) {
        isChanged = true
        val changed = _state.updateAndGet { current -> block(current).let { it.copy(gains = EqualizerSettings.fit(it.gains)) } }
        // Sliders change many times a second: save once they settle.
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(SAVE_DELAY_MS)
            preferences.setEqualizer(changed)
        }
    }

    /** Lets the phone's sound effects know about the player's audio session. */
    fun attach(sessionId: Int) {
        if (sessionId == this.sessionId || sessionId <= 0) return
        if (this.sessionId > 0) announce(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION, this.sessionId)
        this.sessionId = sessionId
        announce(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION, sessionId)
    }

    private fun announce(action: String, session: Int) = context.sendBroadcast(effects(action, session))

    override fun systemPanel(): Intent = effects(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL, sessionId)

    private fun effects(action: String, session: Int) = Intent(action)
        .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, session)
        .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
        .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)

    private companion object {
        const val SAVE_DELAY_MS = 400L
    }
}
