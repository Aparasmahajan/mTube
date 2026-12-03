package com.utube.core.ui.component

import android.content.Context
import android.content.Intent
import com.utube.core.extractor.YouTubeIds

/** Opens the system share sheet with the video's YouTube link. */
fun Context.shareVideo(videoId: String, title: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, title)
        .putExtra(Intent.EXTRA_TEXT, YouTubeIds.watchUrl(videoId))
    startActivity(Intent.createChooser(send, null))
}
