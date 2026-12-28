package com.utube.core.ui.format

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.UnavailableReason
import com.utube.core.extractor.isAgeRestricted
import com.utube.core.ui.R

/** A sentence a user can act on, for any failure the data layer reports. */
@Composable
fun Throwable.userMessage(): String = stringResource(messageRes())

/** [userMessage] outside composition, e.g. for a toast. */
fun Throwable.userMessage(context: Context): String = context.getString(messageRes())

internal fun Throwable.messageRes(): Int = when (this) {
    is ExtractorException.AllSourcesFailed -> when {
        // Says more than how the sources after it failed.
        isAgeRestricted -> R.string.core_ui_error_age_restricted
        else -> failures.lastOrNull()?.error?.messageRes() ?: R.string.core_ui_error_parsing
    }
    is ExtractorException.ContentUnavailable -> when (reason) {
        UnavailableReason.PRIVATE -> R.string.core_ui_error_private
        UnavailableReason.PAID -> R.string.core_ui_error_paid
        UnavailableReason.REMOVED -> R.string.core_ui_error_removed
        UnavailableReason.UPCOMING -> R.string.core_ui_error_upcoming
        UnavailableReason.UNSUPPORTED -> R.string.core_ui_error_unsupported
        UnavailableReason.AGE_RESTRICTED -> R.string.core_ui_error_age_restricted
        UnavailableReason.GEO_BLOCKED -> R.string.core_ui_error_geo_blocked
        UnavailableReason.OTHER -> R.string.core_ui_error_unavailable
    }
    is ExtractorException.BotCheck -> R.string.core_ui_error_bot_check
    is ExtractorException.SignedOut -> R.string.core_ui_error_signed_out
    is ExtractorException.Network -> R.string.core_ui_error_network
    is ExtractorException.ParsingFailed -> R.string.core_ui_error_parsing
    is ExtractorException.NoPlayableStreams -> R.string.core_ui_error_no_streams
    else -> R.string.core_ui_error_generic
}
