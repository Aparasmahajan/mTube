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
import com.utube.core.data.model.SpeedRange
import com.utube.core.data.model.SponsorCategory
import com.utube.core.data.model.ThemeMode
import com.utube.core.data.model.UserPreferences
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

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
                equalizer = EqualizerSettings(
                    enabled = prefs[Keys.EQUALIZER_ENABLED] ?: defaults.equalizer.enabled,
                    preset = prefs[Keys.EQUALIZER_PRESET]?.takeIf { it >= 0 },
                    bandLevels = prefs[Keys.EQUALIZER_BANDS]?.split(',')?.mapNotNull { it.trim().toIntOrNull() }.orEmpty(),
                ),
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
            it[Keys.EQUALIZER_PRESET] = settings.preset ?: -1
            it[Keys.EQUALIZER_BANDS] = settings.bandLevels.joinToString(",")
        }
    }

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
        val EQUALIZER_PRESET = intPreferencesKey("equalizer_preset")
        val EQUALIZER_BANDS = stringPreferencesKey("equalizer_bands")
    }
}
