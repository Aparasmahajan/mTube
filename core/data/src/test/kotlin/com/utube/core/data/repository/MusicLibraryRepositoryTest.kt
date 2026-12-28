package com.utube.core.data.repository

import android.content.Context
import androidx.room.Room
import com.utube.core.data.db.MusicDatabase
import com.utube.core.data.model.SavedQueue
import com.utube.core.extractor.music.AlbumRef
import com.utube.core.extractor.music.ExplorePage
import com.utube.core.extractor.music.MusicItem
import com.utube.core.extractor.music.MusicSearchFilter
import com.utube.core.extractor.music.MusicSearchPage
import com.utube.core.extractor.music.MusicSection
import com.utube.core.extractor.music.QueuePage
import com.utube.core.testing.FakeFeedMemoryRepository
import com.utube.core.testing.FakeMusicExtractor
import com.utube.core.testing.testSong
import kotlin.random.Random
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The music library and Home's Quick picks on a real database. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class MusicLibraryRepositoryTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = Room.inMemoryDatabaseBuilder(context, MusicDatabase::class.java).allowMainThreadQueries().build()
    private val library = DefaultMusicLibraryRepository(db.music())
    private val a = testSong("song0000001")
    private val b = testSong("song0000002")
    private val c = testSong("song0000003")

    @After
    fun close() = db.close()

    private fun List<MusicItem.Song>.ids() = map { it.videoId }

    @Test
    fun samples_areMusicVideos_newOnesOnly() = runBlocking {
        val memory = FakeFeedMemoryRepository()
        val music = FakeMusicExtractor()
        val samples = DefaultSamplesRepository(db.music(), music, memory, Random(1))
        fun video(id: String, seconds: Int = 200) = testSong(id).copy(isVideo = true, durationSeconds = seconds)
        library.setLiked(a, true)
        music.searchPages[MusicSearchFilter.VIDEOS] =
            MusicSearchPage(listOf(MusicSection(null, listOf(video("video000001"), a, video("concert0001", 5_000)))), null)
        music.explorePage = ExplorePage(emptyList(), listOf(MusicSection("New music videos", listOf(video("video000002")))), emptyList())
        val episode = video("episode0001").copy(album = AlbumRef("MPSPshow", "Show"))
        music.queuePage = QueuePage(listOf(video("video000003"), episode), null, null)

        val first = samples.more().ids()
        assertEquals(setOf("video000001", "video000002", "video000003"), first.toSet())
        assertEquals("the artist's videos", "Artist" to MusicSearchFilter.VIDEOS, music.searches.single())
        assertTrue("nothing twice", samples.more(first.toSet()).isEmpty())

        samples.markShown("video000001")
        assertEquals("seen before", setOf("video000002", "video000003"), samples.more().ids().toSet())
        listOf("video000002", "video000003").forEach { samples.markShown(it) }
        assertEquals("rather old ones than none", 3, samples.more().size)
    }

    @Test
    fun aLikedSong_keepsItsDetails() = runBlocking {
        library.setLiked(a, true)

        val liked = library.likedSongs.first().single()
        assertEquals(a.title, liked.title)
        assertEquals(a.artists, liked.artists)
        assertEquals(a.album, liked.album)
        assertEquals(a.durationSeconds, liked.durationSeconds)
        assertEquals(setOf(a.videoId), library.likedIds.first())

        library.setLiked(a, false)
        assertTrue(library.likedSongs.first().isEmpty())
    }

    @Test
    fun playlists_keepTheirOrder_andEachSongOnce() = runBlocking {
        val id = library.createPlaylist(" Mine ")
        library.addToPlaylist(id, listOf(a, b))
        library.addToPlaylist(id, listOf(a, c))

        assertEquals(listOf(a, b, c).ids(), library.playlistSongs(id).first().ids())
        assertEquals("Mine" to 3, library.playlists.first().single().let { it.name to it.songCount })
        assertEquals(setOf(id), library.playlistsContaining(b.videoId).first())

        library.removeFromPlaylist(id, b.videoId)
        library.addToPlaylist(id, listOf(b))
        assertEquals(listOf(a, c, b).ids(), library.playlistSongs(id).first().ids())

        library.deletePlaylist(id)
        assertTrue(library.playlists.first().isEmpty())
        assertTrue(library.playlistsContaining(a.videoId).first().isEmpty())
    }

    @Test
    fun albumsAndArtists_canBeSaved() = runBlocking {
        val album = MusicItem.Album("MPREb_1", "Album", emptyList(), "2013", emptyList(), "Album")
        val artist = MusicItem.Artist("UC1", "Artist", null, emptyList())
        library.setSaved(album, true)
        library.setSaved(artist, true)
        assertEquals(setOf("Album", "Artist"), library.saved.first().map { it.title }.toSet())

        library.setSaved(album, false)
        assertEquals("Artist", library.saved.first().single().title)
    }

    @Test
    fun theQueue_comesBackWhereItWas() = runBlocking {
        assertNull(library.queue())
        library.saveQueue(SavedQueue(listOf(a, b, a), 1, 42_000))
        library.saveQueue(SavedQueue(listOf(a, b, a), 2, 7_000))

        // As after a restart: another repository on the same database.
        val restored = checkNotNull(DefaultMusicLibraryRepository(db.music()).queue())
        assertEquals("a song may be queued twice", listOf(a, b, a).ids(), restored.songs.ids())
        assertEquals(2 to 7_000L, restored.currentIndex to restored.positionMs)

        library.saveQueue(SavedQueue(emptyList(), 0, 0))
        assertNull(library.queue())
    }

    @Test
    fun clearingHistory_keepsLikes() = runBlocking {
        library.setLiked(a, true)
        library.recordPlay(a)
        library.recordPlay(b)
        assertEquals(setOf(a, b).map { it.videoId }.toSet(), library.history.first().ids().toSet())

        library.clearHistory()

        assertTrue(library.history.first().isEmpty())
        assertEquals(listOf(a).ids(), library.likedSongs.first().ids())
    }

    @Test
    fun quickPicks_areOtherSongsEachTime() = runBlocking {
        val music = FakeMusicExtractor()
        music.radios[a.videoId] = QueuePage(listOf(a) + (1..60).map { testSong("radio%06d".format(it)) }, null, null)
        val picks = DefaultMusicPicksRepository(db.music(), music, System::currentTimeMillis, Random(1))
        assertTrue("nothing played yet", picks.picks().quickPicks.isEmpty())
        library.recordPlay(a)

        val first = picks.picks()
        val second = picks.picks()
        val third = picks.picks()

        assertEquals(20, first.quickPicks.size)
        assertEquals("nothing comes back while there's something new", 60, (first.quickPicks + second.quickPicks + third.quickPicks).ids().distinct().size)
        assertEquals("a full shelf once all were shown", 20, picks.picks().quickPicks.size)
        assertTrue("not the song it started from", a.videoId !in first.quickPicks.ids())
        assertEquals(listOf(a).ids(), first.listenAgain.ids())
    }

    @Test
    fun quickPicks_surviveARadioThatFails() = runBlocking {
        library.recordPlay(a)
        val music = FakeMusicExtractor().apply { error = IllegalStateException("offline") }

        val picks = DefaultMusicPicksRepository(db.music(), music, System::currentTimeMillis, Random(1)).picks()

        assertTrue(picks.quickPicks.isEmpty())
        assertEquals(listOf(a).ids(), picks.listenAgain.ids())
    }

    @Test
    fun interleave_takesTurns() {
        assertEquals(listOf(1, 4, 2, 5, 3), interleave(listOf(listOf(1, 2, 3), listOf(4, 5))))
    }
}
