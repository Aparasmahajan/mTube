package com.utube.core.data.model

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** Pure-black backgrounds in dark mode. */
    val amoled: Boolean = false,
    /** Material You wallpaper colors (Android 12+). */
    val dynamicColor: Boolean = true,
)
