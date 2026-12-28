package com.utube.core.ui.format

import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.UnavailableReason
import com.utube.core.extractor.model.SourceFailure
import com.utube.core.ui.R
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class FormattingTest {

    @Test
    fun compactCount_truncatesLikeYouTube() {
        val us = Locale.US
        assertEquals("0", formatCompactCount(0, us))
        assertEquals("999", formatCompactCount(999, us))
        assertEquals("1K", formatCompactCount(1_000, us))
        assertEquals("1.9K", formatCompactCount(1_999, us))
        assertEquals("12K", formatCompactCount(12_999, us))
        assertEquals("999K", formatCompactCount(999_999, us))
        assertEquals("1.2M", formatCompactCount(1_234_567, us))
        assertEquals("3B", formatCompactCount(3_000_000_000, us))
    }

    @Test
    fun compactCount_usesTheLocaleDecimalSeparator() {
        assertEquals("1,5K", formatCompactCount(1_500, Locale.GERMANY))
    }

    @Test
    fun duration_formatsMinutesAndHours() {
        assertEquals("0:05", formatDuration(5))
        assertEquals("10:35", formatDuration(635))
        assertEquals("1:02:03", formatDuration(3_723))
        assertEquals("0:00", formatDuration(-1))
    }

    @Test
    fun errors_mapToActionableMessages() {
        assertEquals(R.string.core_ui_error_network, ExtractorException.Network("x").messageRes())
        assertEquals(
            R.string.core_ui_error_age_restricted,
            ExtractorException.ContentUnavailable(UnavailableReason.AGE_RESTRICTED, "x").messageRes(),
        )
        val allFailed = ExtractorException.AllSourcesFailed("id", listOf(SourceFailure("newpipe", ExtractorException.BotCheck("x"))))
        assertEquals(R.string.core_ui_error_bot_check, allFailed.messageRes())
        val ageThenOffline = ExtractorException.AllSourcesFailed(
            "id",
            listOf(
                SourceFailure("newpipe", ExtractorException.ContentUnavailable(UnavailableReason.AGE_RESTRICTED, "18+")),
                SourceFailure("piped", ExtractorException.Network("x")),
            ),
        )
        assertEquals(R.string.core_ui_error_age_restricted, ageThenOffline.messageRes())
        assertEquals(R.string.core_ui_error_generic, IllegalStateException().messageRes())
    }
}

class RelativeTimeTest {
    private val now = java.time.Instant.parse("2026-12-02T12:00:00Z")
    private fun ago(seconds: Long) = timeAgo(now.minusSeconds(seconds), now)

    @Test
    fun picksTheLargestWholeUnit() {
        assertEquals(AgoUnit.JUST_NOW to 0L, ago(30))
        assertEquals(AgoUnit.MINUTES to 5L, ago(5 * 60 + 59))
        assertEquals(AgoUnit.HOURS to 23L, ago(23 * 3600 + 3599))
        assertEquals(AgoUnit.DAYS to 6L, ago(6 * 86_400))
        assertEquals(AgoUnit.WEEKS to 4L, ago(29 * 86_400))
        assertEquals(AgoUnit.MONTHS to 11L, ago(340 * 86_400))
        assertEquals(AgoUnit.YEARS to 12L, ago(12 * 366 * 86_400L))
    }

    @Test
    fun futureTimes_countAsJustNow() {
        assertEquals(AgoUnit.JUST_NOW to 0L, timeAgo(now.plusSeconds(60), now))
    }
}
