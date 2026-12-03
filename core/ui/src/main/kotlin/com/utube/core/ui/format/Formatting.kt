package com.utube.core.ui.format

import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale

private val UNITS = listOf(1_000_000_000L to "B", 1_000_000L to "M", 1_000L to "K")

/**
 * Short count the way YouTube shows it: 999, 1.2K, 12K, 1.2M. Truncates rather than rounds, so
 * 1,999 views never shows as "2K".
 */
fun formatCompactCount(value: Long, locale: Locale = Locale.getDefault()): String {
    val number = NumberFormat.getNumberInstance(locale).apply { roundingMode = RoundingMode.DOWN }
    val (unit, suffix) = UNITS.firstOrNull { value >= it.first } ?: return number.format(value)
    val scaled = value.toDouble() / unit
    number.maximumFractionDigits = if (scaled < 10) 1 else 0
    return number.format(scaled) + suffix
}

/** 5 → "0:05", 635 → "10:35", 3723 → "1:02:03". */
fun formatDuration(totalSeconds: Long): String {
    val seconds = totalSeconds.coerceAtLeast(0)
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s) else String.format(Locale.ROOT, "%d:%02d", m, s)
}
