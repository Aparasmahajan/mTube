package com.utube.core.data.repository

import com.utube.core.data.model.AudioQuality
import com.utube.core.data.model.EqualizerSettings
import com.utube.core.data.model.FeedPreviews
import com.utube.core.data.model.SpeedRange
import com.utube.core.data.model.SponsorCategory
import com.utube.core.data.model.ThemeMode
import com.utube.core.data.model.UserPreferences
import kotlinx.coroutines.flow.Flow

interface UserPreferencesRepository {
    val preferences: Flow<UserPreferences>

    suspend fun setThemeMode(mode: ThemeMode)

    suspend fun setAmoled(enabled: Boolean)

    suspend fun setDynamicColor(enabled: Boolean)

    suspend fun setBackgroundPlay(enabled: Boolean)

    suspend fun setPictureInPicture(enabled: Boolean)

    suspend fun setSponsorBlock(enabled: Boolean)

    suspend fun setSponsorBlockCategory(category: SponsorCategory, enabled: Boolean)

    suspend fun setReturnDislike(enabled: Boolean)

    suspend fun setHistoryPaused(paused: Boolean)

    suspend fun setPlaybackSpeed(speed: Float)

    suspend fun setSpeedRange(range: SpeedRange)

    suspend fun setHoldSpeed(speed: Float)

    suspend fun setShortsSpeed(speed: Float)

    suspend fun setSeekStepSeconds(seconds: Int)

    /** [wifi]: the setting for unmetered networks, else the one for mobile data. */
    suspend fun setAudioQuality(wifi: Boolean, quality: AudioQuality)

    suspend fun setDownloadQuality(quality: AudioQuality)

    suspend fun setEqualizer(settings: EqualizerSettings)

    suspend fun setNormalizeVolume(enabled: Boolean)

    suspend fun setPipedFallback(enabled: Boolean)

    suspend fun setAutoplayNext(enabled: Boolean)

    suspend fun setFeedPreviews(previews: FeedPreviews)

    suspend fun setAmbientMode(enabled: Boolean)

    suspend fun setFullscreenProgressLine(enabled: Boolean)

    suspend fun setCrossfade(seconds: Int)

    suspend fun setSkipSilence(enabled: Boolean)

    suspend fun setOtherSources(enabled: Boolean)

    suspend fun setJamendoClientId(id: String)

    suspend fun setMusicShuffle(enabled: Boolean)

    suspend fun setDownloadOnWifiOnly(enabled: Boolean)

    suspend fun setPlaylistsOnly(enabled: Boolean)
}
