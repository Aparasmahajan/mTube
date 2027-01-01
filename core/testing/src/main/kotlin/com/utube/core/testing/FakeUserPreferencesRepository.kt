package com.utube.core.testing

import com.utube.core.data.model.AudioQuality
import com.utube.core.data.model.EqualizerSettings
import com.utube.core.data.model.FeedPreviews
import com.utube.core.data.model.SpeedRange
import com.utube.core.data.model.SponsorCategory
import com.utube.core.data.model.ThemeMode
import com.utube.core.data.model.UserPreferences
import com.utube.core.data.repository.UserPreferencesRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

class FakeUserPreferencesRepository(initial: UserPreferences = UserPreferences()) : UserPreferencesRepository {
    override val preferences = MutableStateFlow(initial)

    override suspend fun setThemeMode(mode: ThemeMode) = preferences.update { it.copy(themeMode = mode) }

    override suspend fun setAmoled(enabled: Boolean) = preferences.update { it.copy(amoled = enabled) }

    override suspend fun setDynamicColor(enabled: Boolean) = preferences.update { it.copy(dynamicColor = enabled) }

    override suspend fun setBackgroundPlay(enabled: Boolean) = preferences.update { it.copy(backgroundPlay = enabled) }

    override suspend fun setPictureInPicture(enabled: Boolean) = preferences.update { it.copy(pictureInPicture = enabled) }

    override suspend fun setSponsorBlock(enabled: Boolean) = preferences.update { it.copy(sponsorBlock = enabled) }

    override suspend fun setSponsorBlockCategory(category: SponsorCategory, enabled: Boolean) = preferences.update {
        it.copy(sponsorBlockCategories = if (enabled) it.sponsorBlockCategories + category else it.sponsorBlockCategories - category)
    }

    override suspend fun setReturnDislike(enabled: Boolean) = preferences.update { it.copy(returnDislike = enabled) }

    override suspend fun setHistoryPaused(paused: Boolean) = preferences.update { it.copy(historyPaused = paused) }

    override suspend fun setPlaybackSpeed(speed: Float) = preferences.update { it.copy(playbackSpeed = speed) }

    override suspend fun setSpeedRange(range: SpeedRange) = preferences.update { it.copy(speedRange = range) }
    override suspend fun setHoldSpeed(speed: Float) = preferences.update { it.copy(holdSpeed = speed) }
    override suspend fun setShortsSpeed(speed: Float) = preferences.update { it.copy(shortsSpeed = speed) }
    override suspend fun setSeekStepSeconds(seconds: Int) = preferences.update { it.copy(seekStepSeconds = seconds) }
    override suspend fun setNormalizeVolume(enabled: Boolean) = preferences.update { it.copy(normalizeVolume = enabled) }
    override suspend fun setPipedFallback(enabled: Boolean) = preferences.update { it.copy(pipedFallback = enabled) }
    override suspend fun setAutoplayNext(enabled: Boolean) = preferences.update { it.copy(autoplayNext = enabled) }
    override suspend fun setFeedPreviews(previews: FeedPreviews) = preferences.update { it.copy(feedPreviews = previews) }
    override suspend fun setAmbientMode(enabled: Boolean) = preferences.update { it.copy(ambientMode = enabled) }

    override suspend fun setFullscreenProgressLine(enabled: Boolean) = preferences.update { it.copy(fullscreenProgressLine = enabled) }
    override suspend fun setCrossfade(seconds: Int) = preferences.update { it.copy(crossfadeSeconds = seconds) }
    override suspend fun setSkipSilence(enabled: Boolean) = preferences.update { it.copy(skipSilence = enabled) }
    override suspend fun setOtherSources(enabled: Boolean) = preferences.update { it.copy(otherSources = enabled) }
    override suspend fun setJamendoClientId(id: String) = preferences.update { it.copy(jamendoClientId = id) }
    override suspend fun setMusicShuffle(enabled: Boolean) = preferences.update { it.copy(musicShuffle = enabled) }
    override suspend fun setDownloadOnWifiOnly(enabled: Boolean) = preferences.update { it.copy(downloadOnWifiOnly = enabled) }
    override suspend fun setPlaylistsOnly(enabled: Boolean) = preferences.update { it.copy(playlistsOnly = enabled) }
    override suspend fun setDownloadQuality(quality: AudioQuality) = preferences.update { it.copy(downloadQuality = quality) }
    override suspend fun setEqualizer(settings: EqualizerSettings) = preferences.update { it.copy(equalizer = settings) }
    override suspend fun setAudioQuality(wifi: Boolean, quality: AudioQuality) = preferences.update {
        if (wifi) it.copy(audioQualityWifi = quality) else it.copy(audioQualityMobile = quality)
    }
}
