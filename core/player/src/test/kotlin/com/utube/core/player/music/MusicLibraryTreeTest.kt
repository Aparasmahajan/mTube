package com.utube.core.player.music

import android.os.Bundle
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import com.utube.core.data.model.MusicPicks
import com.utube.core.data.model.SavedQueue
import com.utube.core.extractor.music.BrowseTarget
import com.utube.core.extractor.music.ExplorePage
import com.utube.core.extractor.music.MusicLink
import com.utube.core.extractor.music.MusicMood
import com.utube.core.extractor.music.MusicHomePage
import com.utube.core.extractor.music.MusicItem
import com.utube.core.extractor.music.MusicSearchFilter
import com.utube.core.extractor.music.MusicSearchPage
import com.utube.core.extractor.music.MusicSection
import com.utube.core.extractor.music.QueuePage
import com.utube.core.extractor.music.ShelvesPage
import com.utube.core.testing.FakeMusicController
import com.utube.core.testing.FakeMusicExtractor
import com.utube.core.testing.FakeMusicLibraryRepository
import com.utube.core.testing.FakeMusicPicksRepository
import com.utube.core.testing.testAlbumPage
import com.utube.core.testing.testSong
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** What the car shows and what choosing something in it plays. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MusicLibraryTreeTest {

    private val music = FakeMusicExtractor()
    private val library = FakeMusicLibraryRepository()
    private val picks = FakeMusicPicksRepository()
    private val controller = FakeMusicController()
    private var downloads = emptyList<MusicTrack>()
    private val offline = object : OfflineAudio {
        override suspend fun file(videoId: String): File? = null
        override suspend fun songs() = downloads
    }
    private val context = RuntimeEnvironment.getApplication()
    private val buttons = MusicSessionButtons(context, controller, library)
    private val tree = MusicLibraryTree(context, music, offline, library, picks, RadioQueues(), buttons)
    private var shuffle: Boolean? = null

    private val a = testSong("song0000001")
    private val b = testSong("song0000002")
    private val c = testSong("song0000003")
    private val album = MusicItem.Album("MPREb_album", "Album", emptyList(), "2013", emptyList(), "Album")

    private suspend fun choose(item: MediaItem) = tree.queue(listOf(item)) { shuffle = it }

    private suspend fun say(query: String, focus: String? = null) = choose(
        MediaItem.Builder().setRequestMetadata(
            MediaItem.RequestMetadata.Builder()
                .setSearchQuery(query)
                .setExtras(Bundle().apply { focus?.let { putString(MediaStore.EXTRA_MEDIA_FOCUS, it) } })
                .build(),
        ).build(),
    )

    private val MediaItem.title get() = mediaMetadata.title.toString()
    private val MediaItem.group get() = mediaMetadata.extras?.getString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE)
    private fun MediaItemsWithStartPosition.ids() = mediaItems.map { it.mediaId }

    @Test
    fun fourTabs_withIcons() = runBlocking {
        val tabs = tree.children(MusicLibraryTree.ROOT)

        assertEquals(listOf("Home", "Library", "Explore", "Downloads"), tabs.map { it.title })
        assertTrue(tabs.all { it.mediaMetadata.artworkUri?.scheme == "android.resource" })
        assertTrue(tabs.all { it.mediaMetadata.isBrowsable == true && it.mediaMetadata.isPlayable == false })
    }

    @Test
    fun home_showsShelvesUnderHeadings_andASongPlaysItsShelf() = runBlocking {
        music.homePage = MusicHomePage(listOf(MusicSection("For you", listOf(b, c)), MusicSection("Albums", listOf(album))), null)
        picks.picks = MusicPicks(listenAgain = listOf(a))

        val items = tree.children(MusicLibraryTree.HOME)

        assertEquals(listOf("Listen again", "For you", "For you", "Albums"), items.map { it.group })
        assertEquals("content", items.first().mediaMetadata.artworkUri?.scheme)
        val queue = choose(items[2])
        assertEquals(listOf(b.videoId, c.videoId), queue.ids())
        assertEquals(1, queue.startIndex)
        assertEquals(false, shuffle)
    }

    @Test
    fun home_withoutAConnection_isWhatsDownloaded_untilItsBack() = runBlocking {
        music.error = IOException("offline")
        downloads = listOf(a.toTrack())
        assertEquals(listOf(a.title), tree.children(MusicLibraryTree.HOME).map { it.title })

        music.error = null
        music.homePage = MusicHomePage(listOf(MusicSection("For you", listOf(b))), null)
        assertEquals("not remembered", listOf(b.title), tree.children(MusicLibraryTree.HOME).map { it.title })
    }

    @Test
    fun home_isLoadedAgainAfterAWhile() = runBlocking {
        var now = 0L
        tree.clock = { now }
        tree.children(MusicLibraryTree.HOME)
        tree.children(MusicLibraryTree.HOME)
        assertEquals(1, music.moods.size)

        now = 21 * 60_000L
        tree.children(MusicLibraryTree.HOME)
        assertEquals(2, music.moods.size)
    }

    @Test
    fun aList_canBeShuffled() = runBlocking {
        library.setLiked(a, true)
        library.setLiked(b, true)

        val items = tree.children(MusicLibraryTree.LIKED)
        assertEquals("Shuffle", items.first().title)
        val queue = choose(items.first())

        assertEquals(setOf(a.videoId, b.videoId), queue.ids().toSet())
        assertEquals(true, shuffle)
    }

    @Test
    fun library_hasOwnLists_andWhatsKeptHereAndInTheAccount() = runBlocking {
        library.createPlaylist("Road trip")
        music.accountItems = listOf(album)

        val items = tree.children(MusicLibraryTree.LIBRARY)

        assertEquals(listOf("Liked songs", "Recently played", "Most played", "Road trip", "Album"), items.map { it.title })
        assertEquals(listOf("Your music", "Your music", "Your music", "Playlists", "Albums"), items.map { it.group })
    }

    @Test
    fun explore_hasLinksFirst_andMoodsLast() = runBlocking {
        val target = BrowseTarget("FEmusic_moods", "chill")
        music.explorePage = ExplorePage(listOf(MusicLink("Charts", BrowseTarget("FEmusic_charts", null))), listOf(MusicSection("New", listOf(album))), listOf(MusicMood("Chill", target, null)))
        music.shelves[target] = ShelvesPage("Chill", listOf(MusicSection("Calm", listOf(a))))

        val items = tree.children(MusicLibraryTree.EXPLORE)

        assertEquals(listOf("Charts", "Album", "Chill"), items.map { it.title })
        assertEquals(listOf(a.title), tree.children(items.last().mediaId).map { it.title })
    }

    @Test
    fun aSearchResult_startsItsRadio_withoutDislikedSongs() = runBlocking {
        music.searchPages[MusicSearchFilter.ALL] = MusicSearchPage(listOf(MusicSection("Songs", listOf(a, b))), null)
        music.queuePage = QueuePage(listOf(a, b, c), null, null)
        library.setDisliked(b, true)

        val found = tree.children(MusicLibraryTree.SEARCH + "song")
        val queue = choose(found.first())

        assertEquals(listOf(a.videoId, c.videoId), queue.ids())
    }

    @Test
    fun askingForAnAlbum_playsTheAlbum_andForASongItsRadio() = runBlocking {
        music.searchPages[MusicSearchFilter.ALL] = MusicSearchPage(listOf(MusicSection(null, listOf(c, album))), null)
        music.albums["MPREb_album"] = testAlbumPage()

        assertEquals(listOf(a.videoId, b.videoId), say("album", MediaStore.Audio.Albums.ENTRY_CONTENT_TYPE).ids())
        assertEquals(listOf(c.videoId), say("song three").ids())
    }

    @Test
    fun justPlayMusic_goesOnWithTheLastQueue_orStartsSomething() = runBlocking {
        library.setLiked(c, true)
        assertEquals(listOf(c.videoId), say("").ids())

        library.saveQueue(SavedQueue(listOf(a, b), 1, 42_000))
        val queue = say("")
        assertEquals(listOf(a.videoId, b.videoId), queue.ids())
        assertEquals(1, queue.startIndex)
        assertEquals(42_000, queue.startPositionMs)
    }

    @Test
    fun withoutASavedQueue_thereIsNothingToResume() = runBlocking { assertNull(tree.lastQueue()) }

    @Test
    fun buttons_followTheSong_andRateIt() = runBlocking {
        assertTrue("nothing plays", buttons.layout.first().isEmpty())
        controller.play(listOf(a.toTrack(), b.toTrack()))

        assertEquals(listOf("Like", "Dislike", "Turn shuffle on", "Change repeat", "Start radio"), buttons.layout.first().map { it.displayName.toString() })
        assertTrue(buttons.press(MusicSessionButtons.LIKE))
        assertEquals("Remove from liked songs", buttons.layout.first().first().displayName.toString())

        buttons.press(MusicSessionButtons.DISLIKE)
        assertEquals("on to the next", b.videoId, controller.state.value.current?.videoId)
        assertEquals(setOf(a.videoId), library.dislikedIds.value)
        assertTrue("one or the other", library.likedSongs.value.isEmpty())
        assertFalse(buttons.press("something else"))
    }
}
