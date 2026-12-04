package com.utube.core.data.model

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/**
 * Music streaming quality. YouTube serves lossy audio only: about 160 kbps Opus at best (256 kbps
 * for some Premium sessions), 128 kbps AAC, and 50–70 kbps for low data use.
 */
enum class AudioQuality {
    /** The highest bitrate offered. */
    MAX,

    /** About 128 kbps. */
    NORMAL,

    /** The smallest stream, to save data. */
    LOW,
}

data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** Pure-black backgrounds in dark mode. */
    val amoled: Boolean = false,
    /** Material You wallpaper colors (Android 12+) instead of the neutral default palette. */
    val dynamicColor: Boolean = false,
    /** Keep playing after the app goes to the background or the screen turns off. */
    val backgroundPlay: Boolean = true,
    /** Shrink a playing video into a floating window when leaving the app. */
    val pictureInPicture: Boolean = true,
    /** Skip SponsorBlock segments in [sponsorBlockCategories]. */
    val sponsorBlock: Boolean = true,
    val sponsorBlockCategories: Set<SponsorCategory> = SponsorCategory.DEFAULTS,
    /** Show Return YouTube Dislike estimates next to the like count. */
    val returnDislike: Boolean = true,
    /** Stop adding to watch history (and saving resume positions). */
    val historyPaused: Boolean = false,
    /** Video playback speed; the last one picked is kept. */
    val playbackSpeed: Float = 1f,
    /** Let the speed picker go up to 10× instead of 5×. */
    val extendedSpeedRange: Boolean = false,
    /** How far a double-tap (and the ± buttons) seeks the video, in seconds. */
    val seekStepSeconds: Int = 10,
    /** Music quality on unmetered networks (Wi-Fi). */
    val audioQualityWifi: AudioQuality = AudioQuality.MAX,
    /** Music quality on metered networks (mobile data). */
    val audioQualityMobile: AudioQuality = AudioQuality.NORMAL,
    /** Turn loud songs down to YouTube's reference level, as YouTube Music does. */
    val normalizeVolume: Boolean = true,
    /** The music equalizer, as last set. */
    val equalizer: EqualizerSettings = EqualizerSettings(),
)

/**
 * Music equalizer settings. [preset] is one of the device's presets, by index; null means custom
 * [bandLevels] (millibels, one per band of the device's equalizer).
 */
data class EqualizerSettings(
    val enabled: Boolean = false,
    val preset: Int? = null,
    val bandLevels: List<Int> = emptyList(),
)

/** The double-tap seek steps offered in Settings, as on YouTube. */
val SEEK_STEPS_SECONDS = listOf(5, 10, 15, 30)
