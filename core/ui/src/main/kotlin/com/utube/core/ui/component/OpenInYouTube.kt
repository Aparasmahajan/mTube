package com.utube.core.ui.component

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Opens [videoId] in the YouTube app, or else in the browser. Both are named, since this app opens
 * YouTube links too and would get its own link back.
 */
fun Context.openInYouTube(videoId: String) {
    val link = Uri.parse("https://www.youtube.com/watch?v=$videoId")
    val app = Intent(Intent.ACTION_VIEW, link).setPackage("com.google.android.youtube")
    val browser = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER).setData(link)
    for (intent in listOf(app, browser)) {
        try {
            return startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            // Not installed, or turned off.
        }
    }
}
