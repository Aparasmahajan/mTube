package com.utube.core.player.music

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Any app can ask for a cover, so what it may fetch matters. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class ArtworkProviderTest {

    private val context = RuntimeEnvironment.getApplication()
    private fun source(url: String) = ArtworkProvider.source(ArtworkProvider.uri(context, url))?.toString()

    @Test
    fun covers_comeFromYouTubesImageServers() {
        val cover = "https://lh3.googleusercontent.com/abc=w544-h544-l90-rj"
        val uri = ArtworkProvider.uri(context, cover)

        assertEquals("content", uri.scheme)
        assertEquals("${context.packageName}.covers", uri.authority)
        assertEquals(cover, source(cover))
        assertEquals("https://i.ytimg.com/vi/x/hq720.jpg", source("https://i.ytimg.com/vi/x/hq720.jpg"))
    }

    @Test
    fun nothingElse_isFetched() {
        assertNull(source("http://lh3.googleusercontent.com/abc"))
        assertNull(source("https://example.com/a.jpg"))
        assertNull(source("https://googleusercontent.com.example.com/a.jpg"))
        assertNull(source("https://evilytimg.com/a.jpg"))
        assertNull(source("https://192.168.1.1/"))
        assertNull(source("file:///data/data/com.utube.music/databases/music.db"))
        assertNull(ArtworkProvider.source(Uri.parse("content://${context.packageName}.covers")))
        assertNull(ArtworkProvider.source(Uri.parse("content://${context.packageName}.covers/not%20base64!")))
    }
}
