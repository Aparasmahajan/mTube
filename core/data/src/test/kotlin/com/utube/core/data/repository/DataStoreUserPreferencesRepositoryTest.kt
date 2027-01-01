package com.utube.core.data.repository

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.utube.core.data.model.AudioQuality
import com.utube.core.data.model.EqualizerSettings
import com.utube.core.data.model.FeedPreviews
import com.utube.core.data.model.SponsorCategory
import com.utube.core.data.model.ThemeMode
import com.utube.core.data.model.UserPreferences
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DataStoreUserPreferencesRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun TestScope.repository() = DataStoreUserPreferencesRepository(
        PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { File(tmp.root, "test.preferences_pb") },
        ),
    )

    @Test
    fun emptyStore_emitsDefaults() = runTest {
        assertEquals(UserPreferences(), repository().preferences.first())
    }

    @Test
    fun writes_areReadBack() = runTest {
        val repo = repository()

        repo.setThemeMode(ThemeMode.DARK)
        repo.setAmoled(true)
        repo.setDynamicColor(true)

        assertEquals(
            UserPreferences(themeMode = ThemeMode.DARK, amoled = true, dynamicColor = true),
            repo.preferences.first(),
        )
    }

    @Test
    fun previewsAndAmbientMode_areReadBack() = runTest {
        val repo = repository()

        repo.setFeedPreviews(FeedPreviews.ALWAYS)
        repo.setAmbientMode(false)
        repo.setFullscreenProgressLine(true)

        assertEquals(UserPreferences(feedPreviews = FeedPreviews.ALWAYS, ambientMode = false, fullscreenProgressLine = true), repo.preferences.first())
    }

    @Test
    fun equalizer_isReadBack_withOwnPresets() = runTest {
        val repo = repository()
        val gains = List(10) { it - 4.5f }
        val settings = EqualizerSettings(
            enabled = true,
            gains = gains,
            preset = "Mine, \"loud\"",
            bassBoost = 40,
            surround = 15,
            saved = listOf(EqualizerSettings.SavedPreset("Mine, \"loud\"", gains), EqualizerSettings.SavedPreset("Car", EqualizerSettings.FLAT)),
        )

        repo.setEqualizer(settings)

        assertEquals(settings, repo.preferences.first().equalizer)
    }

    @Test
    fun levelsOfThePhonesOldEqualizer_becomeTheNewBands() {
        val gains = checkNotNull(EqualizerSettings.fromDeviceLevels(listOf(600, 0, 0, 0, -300)))

        assertEquals(6f, gains.first(), 0.01f)
        assertEquals(-3f, gains.last(), 0.01f)
        assertEquals(0f, gains[5], 0.01f)
        assertTrue("in between", gains[2] in 0.5f..5f)
        assertEquals("an unusual phone starts flat", null, EqualizerSettings.fromDeviceLevels(listOf(100, 200, 300)))
    }

    @Test
    fun musicPlayback_isReadBack() = runTest {
        val repo = repository()

        repo.setCrossfade(99)
        repo.setSkipSilence(true)
        repo.setMusicShuffle(true)
        repo.setOtherSources(true)
        repo.setJamendoClientId(" abc123 ")
        repo.setDownloadOnWifiOnly(true)
        repo.setPlaylistsOnly(true)

        assertEquals(UserPreferences(crossfadeSeconds = 12, skipSilence = true, musicShuffle = true, otherSources = true, jamendoClientId = "abc123", downloadOnWifiOnly = true, playlistsOnly = true), repo.preferences.first())
    }

    @Test
    fun shortsSpeed_isApartFromOtherVideos() = runTest {
        val repo = repository()

        repo.setShortsSpeed(1.5f)

        assertEquals(UserPreferences(shortsSpeed = 1.5f), repo.preferences.first())
    }

    @Test
    fun downloadQuality_isApartFromStreaming() = runTest {
        val repo = repository()

        repo.setDownloadQuality(AudioQuality.LOW)

        assertEquals(UserPreferences(downloadQuality = AudioQuality.LOW), repo.preferences.first())
    }

    @Test
    fun themeMode_lastWriteWins() = runTest {
        val repo = repository()

        repo.setThemeMode(ThemeMode.LIGHT)
        repo.setThemeMode(ThemeMode.SYSTEM)

        assertEquals(ThemeMode.SYSTEM, repo.preferences.first().themeMode)
    }

    @Test
    fun playbackAndIntegrationSettings_areReadBack() = runTest {
        val repo = repository()

        repo.setBackgroundPlay(false)
        repo.setPictureInPicture(false)
        repo.setSponsorBlock(false)
        repo.setSponsorBlockCategory(SponsorCategory.SPONSOR, false)
        repo.setSponsorBlockCategory(SponsorCategory.OUTRO, true)
        repo.setReturnDislike(false)

        assertEquals(
            UserPreferences(
                backgroundPlay = false,
                pictureInPicture = false,
                sponsorBlock = false,
                sponsorBlockCategories = setOf(SponsorCategory.SELF_PROMO, SponsorCategory.INTERACTION, SponsorCategory.OUTRO),
                returnDislike = false,
            ),
            repo.preferences.first(),
        )
    }
}
