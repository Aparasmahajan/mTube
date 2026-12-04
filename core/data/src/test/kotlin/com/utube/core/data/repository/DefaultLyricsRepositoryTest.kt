package com.utube.core.data.repository

import com.utube.core.data.lyrics.LyricsCache
import com.utube.core.data.model.LyricLine
import com.utube.core.data.model.Lyrics
import com.utube.core.data.model.LyricsQuery
import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.music.MusicLyrics
import com.utube.core.integrations.LrcLibClient
import com.utube.core.testing.FakeMusicExtractor
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DefaultLyricsRepositoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    /** LrcLib answers by path ("/api/get", "/api/search"); null means 404, a thrown error means offline. */
    private val lrcLibAnswers = mutableMapOf<String, () -> String?>()
    private val lrcLibRequests = mutableListOf<String>()
    private val http = OkHttpClient.Builder()
        .addInterceptor { chain ->
            val url = chain.request().url
            lrcLibRequests += url.encodedPath
            val body = lrcLibAnswers[url.encodedPath]?.invoke()
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(if (body == null) 404 else 200)
                .message("")
                .body((body ?: "").toResponseBody("application/json".toMediaType()))
                .build()
        }
        .build()

    private val music = FakeMusicExtractor()
    private var now = 1_000_000_000L

    private fun repository() = DefaultLyricsRepository(LrcLibClient(http), music, LyricsCache(folder.root, Dispatchers.Unconfined))
        .also { it.clock = { now } }

    private val song = LyricsQuery("song0000001", "Song (Official Video)", "Artist, Guest", "Album", 200)

    @Test
    fun syncedLyricsFromLrcLib_comeFirst_andAreCached() = runTest {
        lrcLibAnswers["/api/get"] = { """{"duration":200,"syncedLyrics":"[00:01.00] one\n[00:02.00] two","plainLyrics":"one\ntwo"}""" }
        music.lyrics["song0000001"] = MusicLyrics("unsynced", "Musixmatch")

        val lyrics = repository().lyrics(song)

        assertEquals(Lyrics.Synced(listOf(LyricLine(1_000, "one"), LyricLine(2_000, "two")), "LRCLIB"), lyrics)
        assertTrue("YouTube Music isn't asked when LrcLib has synced lyrics", music.lyricsRequests.isEmpty())

        lrcLibRequests.clear()
        assertEquals(lyrics, repository().lyrics(song))
        assertTrue("the second lookup comes from the cache", lrcLibRequests.isEmpty())
    }

    @Test
    fun withoutSyncedLyrics_youTubeMusicLyricsAreUsed() = runTest {
        lrcLibAnswers["/api/get"] = { """{"duration":200,"plainLyrics":"lrclib plain"}""" }
        music.lyrics["song0000001"] = MusicLyrics("Line one\nLine two", "Musixmatch")

        assertEquals(Lyrics.Plain("Line one\nLine two", "Musixmatch"), repository().lyrics(song))
    }

    @Test
    fun lrcLibPlainOrInstrumental_isTheLastResort() = runTest {
        lrcLibAnswers["/api/get"] = { """{"duration":200,"instrumental":true}""" }

        assertEquals(Lyrics.Instrumental("LRCLIB"), repository().lyrics(song))
    }

    @Test
    fun noneFound_isRememberedForAWeek() = runTest {
        lrcLibAnswers["/api/search"] = { "[]" }

        assertNull(repository().lyrics(song))
        lrcLibRequests.clear()
        now += DefaultLyricsRepository.NOT_FOUND_TTL_MS - 1
        assertNull(repository().lyrics(song))
        assertTrue(lrcLibRequests.isEmpty())

        now += 2
        repository().lyrics(song)
        assertTrue("a week later it's looked up again", lrcLibRequests.isNotEmpty())
    }

    @Test
    fun oneSourceOffline_stillShowsTheOther_butDoesNotCache() = runTest {
        lrcLibAnswers["/api/get"] = { throw IOException("offline") }
        music.lyrics["song0000001"] = MusicLyrics("words", null)

        assertEquals(Lyrics.Plain("words", null), repository().lyrics(song))

        lrcLibAnswers["/api/get"] = { """{"duration":200,"syncedLyrics":"[00:01.00] synced"}""" }
        assertTrue("LrcLib is tried again once it's back", repository().lyrics(song) is Lyrics.Synced)
    }

    @Test
    fun everySourceFailing_throws() = runTest {
        lrcLibAnswers["/api/get"] = { throw IOException("offline") }
        music.error = ExtractorException.Network("offline")

        try {
            repository().lyrics(song)
            fail("expected the failure to surface")
        } catch (expected: IOException) {
            // The first failure is reported.
        }
    }

    @Test
    fun titlesAndArtists_areCleanedForLrcLib() {
        assertEquals("Song", DefaultLyricsRepository.cleanTitle("Song (Official Video)"))
        assertEquals("Song", DefaultLyricsRepository.cleanTitle("Song [Official Audio] (feat. Someone)"))
        assertEquals("Song", DefaultLyricsRepository.cleanTitle("Song feat. Someone"))
        assertEquals("Song (Remix)", DefaultLyricsRepository.cleanTitle("Song (Remix)"))
        assertEquals("Daft Punk", DefaultLyricsRepository.firstArtist("Daft Punk, Julian Casablancas"))
        assertEquals("Simon & Garfunkel", DefaultLyricsRepository.firstArtist("Simon & Garfunkel"))
    }
}
