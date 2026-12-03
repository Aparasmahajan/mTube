package com.utube.core.ui.format

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.utube.core.ui.R
import java.time.Duration
import java.time.Instant

enum class AgoUnit { JUST_NOW, MINUTES, HOURS, DAYS, WEEKS, MONTHS, YEARS }

/** How long ago [time] was, in the largest whole unit: 400 days → (YEARS, 1). */
fun timeAgo(time: Instant, now: Instant = Instant.now()): Pair<AgoUnit, Long> {
    val elapsed = Duration.between(time, now).coerceAtLeast(Duration.ZERO)
    val days = elapsed.toDays()
    return when {
        days >= 365 -> AgoUnit.YEARS to days / 365
        days >= 30 -> AgoUnit.MONTHS to days / 30
        days >= 7 -> AgoUnit.WEEKS to days / 7
        days >= 1 -> AgoUnit.DAYS to days
        elapsed.toHours() >= 1 -> AgoUnit.HOURS to elapsed.toHours()
        elapsed.toMinutes() >= 1 -> AgoUnit.MINUTES to elapsed.toMinutes()
        else -> AgoUnit.JUST_NOW to 0
    }
}

private fun Duration.coerceAtLeast(min: Duration): Duration = if (this < min) min else this

/** "3 years ago", "5 minutes ago". */
@Composable
fun timeAgoText(time: Instant): String {
    val (unit, amount) = timeAgo(time)
    val count = amount.toInt()
    return when (unit) {
        AgoUnit.JUST_NOW -> stringResource(R.string.core_ui_just_now)
        AgoUnit.MINUTES -> pluralStringResource(R.plurals.core_ui_minutes_ago, count, count)
        AgoUnit.HOURS -> pluralStringResource(R.plurals.core_ui_hours_ago, count, count)
        AgoUnit.DAYS -> pluralStringResource(R.plurals.core_ui_days_ago, count, count)
        AgoUnit.WEEKS -> pluralStringResource(R.plurals.core_ui_weeks_ago, count, count)
        AgoUnit.MONTHS -> pluralStringResource(R.plurals.core_ui_months_ago, count, count)
        AgoUnit.YEARS -> pluralStringResource(R.plurals.core_ui_years_ago, count, count)
    }
}
