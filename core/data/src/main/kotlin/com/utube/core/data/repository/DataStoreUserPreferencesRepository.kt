package com.utube.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.utube.core.data.model.AudioQuality
import com.utube.core.data.model.EqualizerSettings
import com.utube.core.data.model.FeedPreviews
import com.utube.core.data.model.MAX_CROSSFADE_SECONDS
import com.utube.core.data.model.SpeedRange
import com.utube.core.data.model.SponsorCategory
import com.utube.core.data.model.ThemeMode
import com.utube.core.data.model.UserPreferences
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

class DataStoreUserPreferencesRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : UserPreferencesRepository {

    override val preferences: Flow<UserPreferences> = dataStore.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { prefs ->
            val defaults = UserPreferences()
            UserPreferences(
                themeMode = prefs[Keys.THEME_MODE]
                    ?.let { stored -> ThemeMode.entries.firstOrNull { it.name == stored } }
                    ?: defaults.themeMode,
                amoled = prefs[Keys.AMOLED] ?: defaults.amoled,
                dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: defaults.dynamicColor,
                backgroundPlay = prefs[Keys.BACKGROUND_PLAY] ?: defaults.backgroundPlay,
                pictureInPicture = prefs[Keys.PICTURE_IN_PICTURE] ?: defaults.pictureInPicture,
                sponsorBlock = prefs[Keys.SPONSOR_BLOCK] ?: defaults.sponsorBlock,
                sponsorBlockCategories = prefs[Keys.SPONSOR_BLOCK_CATEGORIES]
                    ?.mapNotNullTo(mutableSetOf(), SponsorCategory::fromApiName)
                    ?: defaults.sponsorBlockCategories,
                returnDislike = prefs[Keys.RETURN_DISLIKE] ?: defaults.returnDislike,
                historyPaused = prefs[Keys.HISTORY_PAUSED] ?: defaults.historyPaused,
                playbackSpeed = prefs[Keys.PLAYBACK_SPEED] ?: defaults.playbackSpeed,
                speedRange = SpeedRange(
                    min = prefs[Keys.SPEED_MIN] ?: defaults.speedRange.min,
                    max = prefs[Keys.SPEED_MAX] ?: defaults.speedRange.max,
                    step = prefs[Keys.SPEED_STEP] ?: defaults.speedRange.step,
                ),
                holdSpeed = prefs[Keys.HOLD_SPEED] ?: defaults.holdSpeed,
                shortsSpeed = prefs[Keys.SHORTS_SPEED] ?: defaults.shortsSpeed,
                seekStepSeconds = prefs[Keys.SEEK_STEP_SECONDS] ?: defaults.seekStepSeconds,
                audioQualityWifi = prefs[Keys.AUDIO_QUALITY_WIFI].toAudioQuality() ?: defaults.audioQualityWifi,
                audioQualityMobile = prefs[Keys.AUDIO_QUALITY_MOBILE].toAudioQuality() ?: defaults.audioQualityMobile,
                downloadQuality = prefs[Keys.DOWNLOAD_QUALITY].toAudioQuality() ?: defaults.downloadQuality,
                normalizeVolume = prefs[Keys.NORMALIZE_VOLUME] ?: defaults.normalizeVolume,
                autoplayNext = prefs[Keys.AUTOPLAY_NEXT] ?: defaults.autoplayNext,
                feedPreviews = prefs[Keys.FEED_PREVIEWS]
                    ?.let { stored -> FeedPreviews.entries.firstOrNull { it.name == stored } }
                    ?: defaults.feedPreviews,
                ambientMode = prefs[Keys.AMBIENT_MODE] ?: defaults.ambientMode,
                fullscreenProgressLine = prefs[Keys.FULLSCREEN_PROGRESS_LINE] ?: defaults.fullscreenProgressLine,
                pipedFallback = prefs[Keys.PIPED_FALLBACK] ?: defaults.pipedFallback,
                equalizer = prefs.equalizer(),
                crossfadeSeconds = (prefs[Keys.CROSSFADE_SECONDS] ?: defaults.crossfadeSeconds).coerceIn(0, MAX_CROSSFADE_SECONDS),
                skipSilence = prefs[Keys.SKIP_SILENCE] ?: defaults.skipSilence,
                otherSources = prefs[Keys.OTHER_SOURCES] ?: defaults.otherSources,
                jamendoClientId = prefs[Keys.JAMENDO_CLIENT_ID] ?: defaults.jamendoClientId,
                musicShuffle = prefs[Keys.MUSIC_SHUFFLE] ?: defaults.musicShuffle,
                downloadOnWifiOnly = prefs[Keys.DOWNLOAD_ON_WIFI_ONLY] ?: defaults.downloadOnWifiOnly,
                playlistsOnly = prefs[Keys.PLAYLISTS_ONLY] ?: defaults.playlistsOnly,
            )
        }

    override suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    override suspend fun setAmoled(enabled: Boolean) {
        dataStore.edit { it[Keys.AMOLED] = enabled }
    }

    override suspend fun setDynamicColor(enabled: Boolean) {
        dataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    override suspend fun setBackgroundPlay(enabled: Boolean) {
        dataStore.edit { it[Keys.BACKGROUND_PLAY] = enabled }
    }

    override suspend fun setPictureInPicture(enabled: Boolean) {
        dataStore.edit { it[Keys.PICTURE_IN_PICTURE] = enabled }
    }

    override suspend fun setSponsorBlock(enabled: Boolean) {
        dataStore.edit { it[Keys.SPONSOR_BLOCK] = enabled }
    }

    override suspend fun setSponsorBlockCategory(category: SponsorCategory, enabled: Boolean) {
        dataStore.edit { prefs ->
            val current = prefs[Keys.SPONSOR_BLOCK_CATEGORIES]
                ?: UserPreferences().sponsorBlockCategories.mapTo(mutableSetOf()) { it.apiName }
            prefs[Keys.SPONSOR_BLOCK_CATEGORIES] = if (enabled) current + category.apiName else current - category.apiName
        }
    }

    override suspend fun setReturnDislike(enabled: Boolean) {
        dataStore.edit { it[Keys.RETURN_DISLIKE] = enabled }
    }

    override suspend fun setHistoryPaused(paused: Boolean) {
        dataStore.edit { it[Keys.HISTORY_PAUSED] = paused }
    }

    override suspend fun setPlaybackSpeed(speed: Float) {
        dataStore.edit { it[Keys.PLAYBACK_SPEED] = speed }
    }

    override suspend fun setSpeedRange(range: SpeedRange) {
        dataStore.edit {
            it[Keys.SPEED_MIN] = range.min
            it[Keys.SPEED_MAX] = range.max
            it[Keys.SPEED_STEP] = range.step
        }
    }

    override suspend fun setHoldSpeed(speed: Float) {
        dataStore.edit { it[Keys.HOLD_SPEED] = speed }
    }

    override suspend fun setShortsSpeed(speed: Float) {
        dataStore.edit { it[Keys.SHORTS_SPEED] = speed }
    }

    override suspend fun setSeekStepSeconds(seconds: Int) {
        dataStore.edit { it[Keys.SEEK_STEP_SECONDS] = seconds }
    }

    override suspend fun setAudioQuality(wifi: Boolean, quality: AudioQuality) {
        dataStore.edit { it[if (wifi) Keys.AUDIO_QUALITY_WIFI else Keys.AUDIO_QUALITY_MOBILE] = quality.name }
    }

    override suspend fun setDownloadQuality(quality: AudioQuality) {
        dataStore.edit { it[Keys.DOWNLOAD_QUALITY] = quality.name }
    }

    override suspend fun setNormalizeVolume(enabled: Boolean) {
        dataStore.edit { it[Keys.NORMALIZE_VOLUME] = enabled }
    }

    override suspend fun setPipedFallback(enabled: Boolean) {
        dataStore.edit { it[Keys.PIPED_FALLBACK] = enabled }
    }

    override suspend fun setAutoplayNext(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTOPLAY_NEXT] = enabled }
    }

    override suspend fun setFeedPreviews(previews: FeedPreviews) {
        dataStore.edit { it[Keys.FEED_PREVIEWS] = previews.name }
    }

    override suspend fun setAmbientMode(enabled: Boolean) {
        dataStore.edit { it[Keys.AMBIENT_MODE] = enabled }
    }

    override suspend fun setFullscreenProgressLine(enabled: Boolean) {
        dataStore.edit { it[Keys.FULLSCREEN_PROGRESS_LINE] = enabled }
    }

    override suspend fun setEqualizer(settings: EqualizerSettings) {
        dataStore.edit {
            it[Keys.EQUALIZER_ENABLED] = settings.enabled
            it[Keys.EQUALIZER_GAINS] = settings.gains.joinToString(",")
            it[Keys.EQUALIZER_PRESET_NAME] = settings.preset.orEmpty()
            it[Keys.EQUALIZER_BASS] = settings.bassBoost
            it[Keys.EQUALIZER_SURROUND] = settings.surround
            it[Keys.EQUALIZER_SAVED] = Json.encodeToString(savedPresets, settings.saved.associate { preset -> preset.name to preset.gains })
        }
    }

    private fun Preferences.equalizer(): EqualizerSettings {
        val gains = this[Keys.EQUALIZER_GAINS]?.split(',')?.mapNotNull { it.toFloatOrNull() }
            ?: this[Keys.OLD_EQUALIZER_BANDS]?.split(',')?.mapNotNull { it.trim().toIntOrNull() }?.let(EqualizerSettings::fromDeviceLevels)
        val saved = this[Keys.EQUALIZER_SAVED]?.let { runCatching { Json.decodeFromString(savedPresets, it) }.getOrNull() }.orEmpty()
        return EqualizerSettings(
            enabled = this[Keys.EQUALIZER_ENABLED] ?: false,
            gains = EqualizerSettings.fit(gains.orEmpty()),
            preset = this[Keys.EQUALIZER_PRESET_NAME]?.ifEmpty { null },
            bassBoost = (this[Keys.EQUALIZER_BASS] ?: 0).coerceIn(0, 100),
            surround = (this[Keys.EQUALIZER_SURROUND] ?: 0).coerceIn(0, 100),
            saved = saved.map { (name, levels) -> EqualizerSettings.SavedPreset(name, EqualizerSettings.fit(levels)) },
        )
    }

    override suspend fun setCrossfade(seconds: Int) {
        dataStore.edit { it[Keys.CROSSFADE_SECONDS] = seconds }
    }

    override suspend fun setSkipSilence(enabled: Boolean) {
        dataStore.edit { it[Keys.SKIP_SILENCE] = enabled }
    }

    override suspend fun setOtherSources(enabled: Boolean) {
        dataStore.edit { it[Keys.OTHER_SOURCES] = enabled }
    }

    override suspend fun setJamendoClientId(id: String) {
        dataStore.edit { it[Keys.JAMENDO_CLIENT_ID] = id.trim() }
    }

    override suspend fun setMusicShuffle(enabled: Boolean) {
        dataStore.edit { it[Keys.MUSIC_SHUFFLE] = enabled }
    }

    override suspend fun setDownloadOnWifiOnly(enabled: Boolean) {
        dataStore.edit { it[Keys.DOWNLOAD_ON_WIFI_ONLY] = enabled }
    }

    override suspend fun setPlaylistsOnly(enabled: Boolean) {
        dataStore.edit { it[Keys.PLAYLISTS_ONLY] = enabled }
    }

    private val savedPresets = MapSerializer(String.serializer(), ListSerializer(Float.serializer()))

    private fun String?.toAudioQuality(): AudioQuality? = AudioQuality.entries.firstOrNull { it.name == this }

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val AMOLED = booleanPreferencesKey("amoled")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val BACKGROUND_PLAY = booleanPreferencesKey("background_play")
        val PICTURE_IN_PICTURE = booleanPreferencesKey("picture_in_picture")
        val SPONSOR_BLOCK = booleanPreferencesKey("sponsor_block")
        val SPONSOR_BLOCK_CATEGORIES = stringSetPreferencesKey("sponsor_block_categories")
        val RETURN_DISLIKE = booleanPreferencesKey("return_dislike")
        val HISTORY_PAUSED = booleanPreferencesKey("history_paused")
        val PLAYBACK_SPEED = floatPreferencesKey("playback_speed")
        val SPEED_MIN = floatPreferencesKey("speed_min")
        val SPEED_MAX = floatPreferencesKey("speed_max")
        val SPEED_STEP = floatPreferencesKey("speed_step")
        val HOLD_SPEED = floatPreferencesKey("hold_speed")
        val SHORTS_SPEED = floatPreferencesKey("shorts_speed")
        val SEEK_STEP_SECONDS = intPreferencesKey("seek_step_seconds")
        val AUDIO_QUALITY_WIFI = stringPreferencesKey("audio_quality_wifi")
        val AUDIO_QUALITY_MOBILE = stringPreferencesKey("audio_quality_mobile")
        val DOWNLOAD_QUALITY = stringPreferencesKey("download_quality")
        val NORMALIZE_VOLUME = booleanPreferencesKey("normalize_volume")
        val PIPED_FALLBACK = booleanPreferencesKey("piped_fallback")
        val AUTOPLAY_NEXT = booleanPreferencesKey("autoplay_next")
        val FEED_PREVIEWS = stringPreferencesKey("feed_previews")
        val AMBIENT_MODE = booleanPreferencesKey("ambient_mode")
        val FULLSCREEN_PROGRESS_LINE = booleanPreferencesKey("fullscreen_progress_line")
        val EQUALIZER_ENABLED = booleanPreferencesKey("equalizer_enabled")
        val EQUALIZER_GAINS = stringPreferencesKey("equalizer_gains")
        val EQUALIZER_PRESET_NAME = stringPreferencesKey("equalizer_preset_name")
        val EQUALIZER_BASS = intPreferencesKey("equalizer_bass")
        val EQUALIZER_SURROUND = intPreferencesKey("equalizer_surround")
        val EQUALIZER_SAVED = stringPreferencesKey("equalizer_saved")

        /** Levels of the phone's own equalizer, up to 0.1.2. */
        val OLD_EQUALIZER_BANDS = stringPreferencesKey("equalizer_bands")
        val CROSSFADE_SECONDS = intPreferencesKey("crossfade_seconds")
        val OTHER_SOURCES = booleanPreferencesKey("other_sources")
        val JAMENDO_CLIENT_ID = stringPreferencesKey("jamendo_client_id")
        val MUSIC_SHUFFLE = booleanPreferencesKey("music_shuffle")
        val SKIP_SILENCE = booleanPreferencesKey("skip_silence")
        val DOWNLOAD_ON_WIFI_ONLY = booleanPreferencesKey("download_on_wifi_only")
        val PLAYLISTS_ONLY = booleanPreferencesKey("playlists_only")
    }
}
