package com.utube.music

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.annotation.OptIn
import androidx.lifecycle.ViewModelProvider
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaBrowser
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import com.google.common.util.concurrent.ListenableFuture
import com.utube.core.player.PlaybackService
import com.utube.core.testing.testSong
import com.utube.feature.musicplayer.MusicPlayerViewModel
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Connects to the playback service like Android Auto does, over the real session. */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = UTubeApplication::class, sdk = [35])
class CarConnectionTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val service = Robolectric.buildService(PlaybackService::class.java)
    private lateinit var browser: MediaBrowser

    @Before
    fun connect() {
        service.create()
        val component = ComponentName(context, PlaybackService::class.java)
        val binder = service.get().onBind(Intent(MediaLibraryService.SERVICE_INTERFACE))
        shadowOf(RuntimeEnvironment.getApplication()).setComponentNameAndServiceForBindService(component, binder)
        browser = MediaBrowser.Builder(context, SessionToken(context, component)).buildAsync().await()
    }

    @After
    fun disconnect() {
        browser.release()
        service.destroy()
    }

    private fun waitUntil(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (!condition()) {
            assertTrue("timed out: $what", System.nanoTime() < end)
            shadowOf(Looper.getMainLooper()).idleFor(20, TimeUnit.MILLISECONDS)
            Thread.sleep(5)
        }
    }

    private fun <T> ListenableFuture<T>.await(): T {
        waitUntil("an answer") { isDone }
        return get()
    }

    @Test
    fun theTabs_areThere_andTheLibraryWorksWithoutAConnection() {
        val root = checkNotNull(browser.getLibraryRoot(null).await().value)
        val tabs = browser.getChildren(root.mediaId, 0, Int.MAX_VALUE, null).await()

        assertEquals(LibraryResult.RESULT_SUCCESS, tabs.resultCode)
        assertEquals(listOf("Home", "Library", "Explore", "Downloads"), tabs.value?.map { it.mediaMetadata.title.toString() })
        val library = browser.getChildren(checkNotNull(tabs.value)[1].mediaId, 0, Int.MAX_VALUE, null).await()
        assertEquals("Liked songs", library.value?.first()?.mediaMetadata?.title.toString())
    }

    @Test
    fun theButtons_likeWhatsPlaying() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var player: MusicPlayerViewModel
            scenario.onActivity { player = ViewModelProvider(it)[MusicPlayerViewModel::class.java] }
            player.addToQueue(testSong("song0000001"))
            waitUntil("buttons") { browser.customLayout.isNotEmpty() }
            assertEquals("Like", browser.customLayout.first().displayName.toString())

            browser.sendCustomCommand(checkNotNull(browser.customLayout.first().sessionCommand), android.os.Bundle.EMPTY).await()

            waitUntil("liked") { browser.customLayout.first().displayName.toString() == "Remove from liked songs" }
            assertNotNull(browser.currentMediaItem)
            player.close()
        }
    }
}
