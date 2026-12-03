package com.utube.core.ui.format

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.utube.core.extractor.model.VideoSummary
import com.utube.core.ui.R

private fun Long.quantity(): Int = coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

@Composable
fun viewsText(count: Long): String =
    pluralStringResource(R.plurals.core_ui_views, count.quantity(), formatCompactCount(count))

@Composable
fun subscribersText(count: Long): String =
    pluralStringResource(R.plurals.core_ui_subscribers, count.quantity(), formatCompactCount(count))

@Composable
fun videoCountText(count: Long): String =
    pluralStringResource(R.plurals.core_ui_videos, count.quantity(), formatCompactCount(count))

/** "1.2K views • 3 days ago", skipping whatever is unknown. */
@Composable
fun VideoSummary.statsLine(): String = listOfNotNull(
    viewCount?.let { viewsText(it) },
    uploadedText ?: uploadDate?.let { timeAgoText(it) },
).joinToString(SEPARATOR)

@Composable
fun liveLabel(): String = stringResource(R.string.core_ui_live)

const val SEPARATOR = " · "
