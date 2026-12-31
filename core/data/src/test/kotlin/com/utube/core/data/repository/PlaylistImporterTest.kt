package com.utube.core.data.repository

import com.utube.core.data.model.ImportList
import com.utube.core.data.model.ImportProgress.Status
import com.utube.core.data.model.ImportSong
import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.music.MusicItem
import com.utube.core.extractor.music.MusicPlaylistPage
import com.utube.core.extractor.music.MusicSearchFilter
import com.utube.core.extractor.music.MusicSearchPage
import com.utube.core.extractor.music.MusicSection
import com.utube.core.extractor.music.TrackPage
import com.utube.core.integrations.SpotifyClient
import com.utube.core.testing.FakeMusicExtractor
import com.utube.core.testing.FakeMusicLibraryRepository
import com.utube.core.testing.testSong
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistImporterTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val music = FakeMusicExtractor()
    private val library = FakeMusicLibraryRepository()

    /** What Spotify answers; null: no connection. */
    private var spotifyPage: String? = null
    private val spotify = SpotifyClient(
        OkHttpClient.Builder().addInterceptor { chain ->
            val page = spotifyPage ?: throw IOException("offline")
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(page.toResponseBody()).build()
        }.build(),
    )

    private fun TestScope.importer() = DefaultPlaylistImporter(music, spotify, library, ImportStore(file), this)

    private val file by lazy { folder.root.resolve("import.json") }

    private fun ids(range: IntRange) = range.map { "song%07d".format(it) }

    private fun byId(ids: List<String>) = ids.map { ImportSong("", "", videoId = it) }

    private suspend fun DefaultPlaylistImporter.failure(link: String) = (runCatching { read(link) }.exceptionOrNull() as LinkException).reason

    @Test
    fun songsByIdAndByName_inTheirOrder_andTheRestIsReported() = runTest {
        ids(1..3).forEach { music.songs[it] = testSong(it) }
        music.searchPages[MusicSearchFilter.SONGS] = MusicSearchPage(listOf(MusicSection(null, listOf(testSong("wanted00001", "Wanted")))), null)
        val gone = ImportSong("", "", videoId = "gone0000001")
        val unknown = ImportSong("Never heard of it", "Nobody")
        val importer = importer()

        importer.start(listOf(ImportList("Mine", byId(ids(1..2)) + ImportSong("Wanted", "Artist", 200) + gone + unknown + byId(ids(3..3)))))
        advanceUntilIdle()

        val progress = importer.progress.value!!
        assertEquals(Status.DONE, progress.status)
        assertEquals(listOf(gone, unknown), progress.missing)
        assertEquals(6 to 4, progress.done to progress.added)
        assertEquals("Mine", library.playlists.first().single().name)
        assertEquals(ids(1..2) + "wanted00001" + ids(3..3), library.playlistSongs(progress.playlistIds.single()).first().map { it.videoId })

        assertFalse("nothing left to go on with", file.exists())
        importer.close()
        assertNull(importer.progress.value)
    }

    @Test
    fun anExtendedVersion_onlyWhenThereIsNothingCloser() = runTest {
        fun results(filter: MusicSearchFilter, vararg songs: MusicItem.Song) {
            music.searchPages[filter] = MusicSearchPage(listOf(MusicSection(null, songs.toList())), null)
        }
        val extended = testSong("extended001", "Wanted").copy(durationSeconds = 470)
        results(MusicSearchFilter.SONGS, extended)
        val importer = importer()
        val list = listOf(ImportList("Mine", listOf(ImportSong("Wanted", "Artist", 200))))

        importer.start(list)
        advanceUntilIdle()
        assertEquals(listOf("extended001"), library.contents.value.values.single().map { it.videoId })

        results(MusicSearchFilter.VIDEOS, testSong("video000001", "Artist - Wanted (Official Video)").copy(isVideo = true))
        importer.start(list)
        advanceUntilIdle()
        assertEquals(listOf("video000001"), library.contents.value.values.last().map { it.videoId })
    }

    @Test
    fun severalLists_becomeSeveralPlaylists_exceptEmptyHanded() = runTest {
        ids(1..45).forEach { music.songs[it] = testSong(it) }
        val importer = importer()

        importer.start(listOf(ImportList("One", byId(ids(1..42))), ImportList("None", byId(listOf("gone0000001"))), ImportList("Two", byId(ids(43..45)))))
        advanceUntilIdle()

        assertEquals(listOf("One" to 42, "Two" to 3), library.playlists.first().map { it.name to it.songCount })
        assertEquals(46, importer.progress.value?.done)
    }

    @Test
    fun aLostConnection_pausesIt_andItGoesOnWhereItWas() = runTest {
        ids(1..45).forEach { music.songs[it] = testSong(it) }
        val importer = importer()
        music.error = ExtractorException.Network("offline")

        importer.start(listOf(ImportList("Mine", byId(ids(1..45)))))
        advanceUntilIdle()
        assertEquals(Status.NO_CONNECTION, importer.progress.value?.status)
        assertTrue("nothing to show for it yet", library.playlists.first().isEmpty())

        music.error = null
        importer.resume()
        advanceUntilIdle()
        assertEquals(Status.DONE, importer.progress.value?.status)
        assertEquals(ids(1..45), library.contents.value.values.single().map { it.videoId })
    }

    @Test
    fun aRefusal_stopsTheSearches() = runTest {
        val importer = importer()
        music.error = ExtractorException.Network("Sorry...", httpCode = 403)

        importer.start(listOf(ImportList("Mine", List(30) { ImportSong("Song $it", "Artist") })))
        advanceUntilIdle()

        assertEquals(Status.REFUSED, importer.progress.value?.status)
        assertEquals("asked once more, after a good while", 31_500, currentTime)
    }

    @Test
    fun whatWasFoundBeforeARefusal_isKept() = runTest {
        music.searchPages[MusicSearchFilter.SONGS] = MusicSearchPage(listOf(MusicSection(null, listOf(testSong("wanted00001", "Wanted")))), null)
        music.searchErrors["Second Artist"] = ExtractorException.Network("Sorry...", httpCode = 429)
        val importer = importer()

        importer.start(listOf(ImportList("Mine", listOf(ImportSong("Wanted", "Artist", 200), ImportSong("Second", "Artist")))))
        advanceUntilIdle()

        assertEquals(Status.REFUSED, importer.progress.value?.status)
        assertEquals(1 to 1, importer.progress.value?.let { it.done to it.added })
        assertEquals(listOf("wanted00001"), library.contents.value.values.single().map { it.videoId })
    }

    @Test
    fun aSearchYouTubeCantMakeSenseOf_isASongNotFound() = runTest {
        val odd = ImportSong("Odd", "Artist")
        music.searchErrors["Odd Artist"] = ExtractorException.Network("HTTP 400", httpCode = 400)
        val importer = importer()

        importer.start(listOf(ImportList("Mine", listOf(odd))))
        advanceUntilIdle()

        assertEquals(Status.DONE, importer.progress.value?.status)
        assertEquals(listOf(odd), importer.progress.value?.missing)
    }

    @Test
    fun searches_goOutOneByOne() = runTest {
        val importer = importer()

        importer.start(listOf(ImportList("Mine", List(10) { ImportSong("Song $it", "Artist") })))
        advanceTimeBy(6_100)

        assertEquals("two songs, looked for among songs and videos", 4, music.searches.size)
        importer.pause()
    }

    @Test
    fun anImport_goesOnAfterTheAppWasClosed() = runTest {
        ids(1..120).forEach { music.songs[it] = testSong(it) }
        val unknown = ImportSong("Unknown", "Nobody")
        val before = importer()
        before.start(listOf(ImportList("One", byId(ids(1..60)) + unknown), ImportList("Two", byId(ids(61..120)))))
        // Stopped at the first song that has to be searched for.
        advanceTimeBy(1_000)
        before.pause()
        advanceUntilIdle()

        val after = importer()
        advanceUntilIdle()
        assertEquals(Status.PAUSED, after.progress.value?.status)
        assertEquals(60, after.progress.value?.done)

        after.resume()
        advanceUntilIdle()
        assertEquals(Status.DONE, after.progress.value?.status)
        assertEquals(listOf(unknown), after.progress.value?.missing)
        assertEquals(listOf(ids(1..60), ids(61..120)), library.contents.value.values.map { songs -> songs.map { it.videoId } })
    }

    @Test
    fun pausing_leavesNoSongOutOrTwice() = runTest {
        val importer = importer()
        ids(1..45).forEach { music.songs[it] = testSong(it) }
        music.error = ExtractorException.Network("slow")

        importer.start(listOf(ImportList("Mine", byId(ids(1..45)))))
        runCurrent() // waiting to try again
        importer.pause()
        assertEquals(Status.PAUSED, importer.progress.value?.status)
        music.error = null
        advanceUntilIdle()
        assertEquals("really paused", 0, importer.progress.value?.done)

        importer.resume()
        advanceUntilIdle()
        assertEquals(ids(1..45), library.contents.value.values.single().map { it.videoId })
        assertEquals(45, importer.progress.value?.done)
    }

    @Test
    fun aYouTubeLink_bringsAllPages() = runTest {
        music.playlists["PLabc"] = MusicPlaylistPage("VLPLabc", "Mix", null, null, null, null, emptyList(), listOf(testSong("song0000001")), "more")
        music.playlistMorePage = TrackPage(listOf(testSong("song0000002")), null)
        val importer = importer()

        val list = importer.read("My mix https://music.youtube.com/playlist?list=PLabc&si=x")

        assertEquals("Mix", list.name)
        importer.start(listOf(list))
        advanceUntilIdle()
        assertEquals("nothing to look for", 0, music.searches.size)
        assertEquals(ids(1..2), library.contents.value.values.single().map { it.videoId })
    }

    @Test
    fun aSpotifyLink() = runTest {
        spotifyPage = """<script id="__NEXT_DATA__" type="application/json">{"props":{"pageProps":{"state":{"data":{"entity":{
            "name":"Hits","trackList":[{"title":"A","subtitle":"B","duration":200000,"entityType":"track"}]}}}}}}</script>"""

        assertEquals(ImportList("Hits", listOf(ImportSong("A", "B", 200))), importer().read("https://open.spotify.com/playlist/37i9dQZF1DX4UtSsGT1Sbe"))
    }

    @Test
    fun whatIsWrongWithALink() = runTest {
        val importer = importer()

        assertEquals(LinkException.Reason.NOT_A_PLAYLIST_LINK, importer.failure("https://example.com"))
        assertEquals(LinkException.Reason.NO_CONNECTION, importer.failure("https://open.spotify.com/playlist/37i9dQZF1DX4UtSsGT1Sbe"))
        music.error = ExtractorException.Network("gone", httpCode = 404)
        assertEquals(LinkException.Reason.NOT_FOUND, importer.failure("https://youtube.com/playlist?list=PLabc"))
        music.error = ExtractorException.Network("offline")
        assertEquals(LinkException.Reason.NO_CONNECTION, importer.failure("https://youtube.com/playlist?list=PLabc"))
    }
}
