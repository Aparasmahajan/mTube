package com.utube.core.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/** Brand red: logo, live badges and the playback progress bar. Everything else is neutral. */
val BrandRed = Color(0xFFFF0033)

private val Ink = Color(0xFF0F0F0F)
private val Paper = Color(0xFFFFFFFF)
private val LightGray = Color(0xFFF2F2F2)
private val DarkGray = Color(0xFF272727)

// A neutral video-app palette: content first, no tinted surfaces. The "primary" role is ink on
// paper (and the reverse in dark mode), which gives high-contrast pills and selected chips.

internal val LightColors = lightColorScheme(
    primary = Ink,
    onPrimary = Paper,
    primaryContainer = LightGray,
    onPrimaryContainer = Ink,
    secondary = Color(0xFF606060),
    onSecondary = Paper,
    secondaryContainer = Ink,
    onSecondaryContainer = Paper,
    tertiary = BrandRed,
    onTertiary = Paper,
    background = Paper,
    onBackground = Ink,
    surface = Paper,
    onSurface = Ink,
    surfaceVariant = LightGray,
    onSurfaceVariant = Color(0xFF606060),
    surfaceContainerLowest = Paper,
    surfaceContainerLow = Paper,
    surfaceContainer = Paper,
    surfaceContainerHigh = LightGray,
    surfaceContainerHighest = Color(0xFFE5E5E5),
    outline = Color(0xFFCCCCCC),
    outlineVariant = Color(0xFFE5E5E5),
    error = Color(0xFFCC0000),
)

internal val DarkColors = darkColorScheme(
    primary = Color(0xFFF1F1F1),
    onPrimary = Ink,
    primaryContainer = DarkGray,
    onPrimaryContainer = Color(0xFFF1F1F1),
    secondary = Color(0xFFAAAAAA),
    onSecondary = Ink,
    secondaryContainer = Color(0xFFF1F1F1),
    onSecondaryContainer = Ink,
    tertiary = BrandRed,
    onTertiary = Paper,
    background = Ink,
    onBackground = Color(0xFFF1F1F1),
    surface = Ink,
    onSurface = Color(0xFFF1F1F1),
    surfaceVariant = DarkGray,
    onSurfaceVariant = Color(0xFFAAAAAA),
    surfaceContainerLowest = Ink,
    surfaceContainerLow = Ink,
    surfaceContainer = Ink,
    surfaceContainerHigh = Color(0xFF212121),
    surfaceContainerHighest = DarkGray,
    outline = Color(0xFF3F3F3F),
    outlineVariant = Color(0xFF3F3F3F),
    error = Color(0xFFFF4E45),
)

/** Pure-black surfaces for OLED screens. Accent colors are left untouched. */
internal fun ColorScheme.toAmoled(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color.Black,
    surfaceContainer = Color.Black,
)

/** Link blue for descriptions, readable on both themes. */
val linkColor: Color
    @Composable
    @ReadOnlyComposable
    get() = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xFF3EA6FF) else Color(0xFF065FD4)
