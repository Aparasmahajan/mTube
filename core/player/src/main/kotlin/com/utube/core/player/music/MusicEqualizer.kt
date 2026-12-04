package com.utube.core.player.music

import android.media.audiofx.Equalizer
import android.util.Log
import com.utube.core.data.model.EqualizerSettings
import com.utube.core.data.repository.UserPreferencesRepository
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
import kotlinx.coroutines.launch

/** One band of the device's equalizer: its center frequency and current level (millibels). */
data class EqualizerBand(val centerHz: Int, val level: Int)

/** What the device's equalizer offers and how it's set. */
data class EqualizerState(
    val enabled: Boolean,
    val bands: List<EqualizerBand>,
    /** Band level range, millibels. */
    val minLevel: Int,
    val maxLevel: Int,
    val presets: List<String>,
    /** The preset in use, by index; null for custom band levels. */
    val preset: Int?,
)

/** The music player's equalizer. [state] is null where the device has none. */
interface MusicEqualizer {
    val state: StateFlow<EqualizerState?>

    fun setEnabled(enabled: Boolean)

    fun usePreset(index: Int)

    fun setBandLevel(band: Int, level: Int)
}

/**
 * The platform equalizer ([Equalizer]) on the music player's audio session: it runs in the
 * device's audio pipeline, so it adds no latency. Settings are saved and applied again whenever
 * the session (re)starts.
 */
@Singleton
internal class AndroidMusicEqualizer @Inject constructor(
    private val preferences: UserPreferencesRepository,
) : MusicEqualizer {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var equalizer: Equalizer? = null
    private var saveJob: Job? = null

    private val _state = MutableStateFlow<EqualizerState?>(null)
    override val state: StateFlow<EqualizerState?> = _state.asStateFlow()

    /** Attaches to the player's audio [sessionId], restoring the saved settings. */
    fun attach(sessionId: Int) {
        equalizer?.release()
        equalizer = null
        _state.value = null
        val effect = try {
            Equalizer(0, sessionId)
        } catch (e: Exception) {
            // Some devices and emulators have no equalizer effect.
            Log.w(TAG, "No equalizer on this device", e)
            return
        }
        equalizer = effect
        scope.launch {
            val saved = preferences.preferences.first().equalizer
            if (equalizer !== effect) return@launch
            val preset = saved.preset?.takeIf { it < effect.numberOfPresets }
            runCatching {
                when {
                    preset != null -> effect.usePreset(preset.toShort())
                    saved.bandLevels.size == effect.numberOfBands.toInt() ->
                        saved.bandLevels.forEachIndexed { band, level -> effect.setBandLevel(band.toShort(), level.toShort()) }
                }
                effect.enabled = saved.enabled
            }
            publish(preset)
        }
    }

    override fun setEnabled(enabled: Boolean) = change { effect ->
        effect.enabled = enabled
        _state.value?.preset
    }

    override fun usePreset(index: Int) = change { effect ->
        effect.usePreset(index.toShort())
        index
    }

    override fun setBandLevel(band: Int, level: Int) = change { effect ->
        effect.setBandLevel(band.toShort(), level.toShort())
        null
    }

    /** Applies [block] (which returns the preset now in use), then publishes and saves. */
    private fun change(block: (Equalizer) -> Int?) {
        val effect = equalizer ?: return
        val preset = runCatching { block(effect) }.getOrElse {
            Log.w(TAG, "Equalizer change failed", it)
            return
        }
        publish(preset)
        // Sliders change levels many times a second: save once they settle.
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(SAVE_DELAY_MS)
            val state = _state.value ?: return@launch
            preferences.setEqualizer(EqualizerSettings(state.enabled, state.preset, state.bands.map { it.level }))
        }
    }

    private fun publish(preset: Int?) {
        val effect = equalizer ?: return
        _state.value = runCatching {
            val range = effect.bandLevelRange
            EqualizerState(
                enabled = effect.enabled,
                bands = (0 until effect.numberOfBands).map { band ->
                    EqualizerBand(centerHz = effect.getCenterFreq(band.toShort()) / 1000, level = effect.getBandLevel(band.toShort()).toInt())
                },
                minLevel = range[0].toInt(),
                maxLevel = range[1].toInt(),
                presets = (0 until effect.numberOfPresets).map { effect.getPresetName(it.toShort()) },
                preset = preset,
            )
        }.getOrNull()
    }

    private companion object {
        const val TAG = "MusicEqualizer"
        const val SAVE_DELAY_MS = 400L
    }
}
