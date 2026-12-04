package com.utube.core.data.model

enum class ThemeMode { SYSTEM, LIGHT, DARK }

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
)
