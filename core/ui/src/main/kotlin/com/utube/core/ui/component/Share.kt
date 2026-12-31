package com.utube.core.ui.component

import android.content.Context
import android.content.Intent
import com.utube.core.extractor.YouTubeIds

/** Opens the system share sheet with the video's YouTube link. */
fun Context.shareVideo(videoId: String, title: String) = share(YouTubeIds.watchUrl(videoId), title)

/** Opens the system share sheet with the song's YouTube Music link. */
fun Context.shareSong(videoId: String, title: String) = share("https://music.youtube.com/watch?v=$videoId", title)

private fun Context.share(link: String, title: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, title)
        .putExtra(Intent.EXTRA_TEXT, link)
    startActivity(Intent.createChooser(send, null))
}
