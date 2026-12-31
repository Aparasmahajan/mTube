package com.utube.core.data.music

import com.utube.core.data.model.UserPreferences
import com.utube.core.integrations.FreeQuality
import com.utube.core.integrations.FreeTrack
import com.utube.core.testing.FakeUserPreferencesRepository
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FreeMusicFinderTest {

    private val preferences = FakeUserPreferencesRepository(UserPreferences(otherSources = true, jamendoClientId = "key"))
    private var archived = emptyList<FreeTrack>()
    private var onJamendo = emptyList<FreeTrack>()
    private var error: IOException? = null
    private val asked = mutableListOf<String>()
    private val finder = FreeMusicFinder(
        preferences,
        archive = { artist ->
            asked += "archive: $artist"
            error?.let { throw it }
            archived
        },
        jamendo = { _, title, artist ->
            asked += "jamendo: $artist, $title"
            onJamendo
        },
    )

    private fun track(quality: FreeQuality, title: String = "Knock Knock", artists: String = "Broke For Free", seconds: Int? = 156, canSave: Boolean = true) =
        FreeTrack(title, artists, seconds, "https://example.org/$title/$quality", quality, "Somewhere", "https://example.org", canSave)

    private suspend fun find(toSave: Boolean = false) = finder.find("song0000001", "Knock Knock", "Broke For Free, Guest", 157, toSave)

    @Test
    fun findsTheBestFile_andAsksOnce() = runTest {
        archived = listOf(track(FreeQuality.MP3_320), track(FreeQuality.FLAC_24), track(FreeQuality.FLAC))

        assertEquals(FreeQuality.FLAC_24, find()?.quality)
        find()

        assertEquals(listOf("archive: Broke For Free", "jamendo: Broke For Free, Knock Knock"), asked.sorted())
    }

    @Test
    fun anotherRecording_isNotTheSong() = runTest {
        archived = listOf(
            track(FreeQuality.FLAC, title = "Knock Knock (Live)"),
            track(FreeQuality.FLAC, seconds = 200),
            track(FreeQuality.FLAC, seconds = null),
            track(FreeQuality.FLAC, artists = "Another Band"),
            track(FreeQuality.FLAC, title = "Something Else"),
        )
        assertNull(find())
    }

    @Test
    fun turnedOff_nobodyIsAsked() = runTest {
        preferences.setOtherSources(false)
        archived = listOf(track(FreeQuality.FLAC))

        assertNull(find())
        assertTrue(asked.isEmpty())
    }

    @Test
    fun whatMayNotBeSaved_isOnlyStreamed() = runTest {
        onJamendo = listOf(track(FreeQuality.FLAC, canSave = false))
        archived = listOf(track(FreeQuality.MP3_320))

        assertEquals(FreeQuality.FLAC, find()?.quality)
        assertEquals(FreeQuality.MP3_320, find(toSave = true)?.quality)
    }

    @Test
    fun withoutAKey_jamendoIsLeftOut() = runTest {
        preferences.setJamendoClientId("")
        find()
        assertEquals(listOf("archive: Broke For Free"), asked)
    }

    @Test
    fun anUnreachableSource_isAskedAgain_andTheOtherStillCounts() = runTest {
        error = IOException("offline")
        assertNull(find())

        error = null
        archived = listOf(track(FreeQuality.FLAC))
        assertEquals(FreeQuality.FLAC, find()?.quality)
    }

    @Test
    fun aFileThatDoesntPlay_isntOfferedAgain() = runTest {
        assertFalse("nothing from here", finder.giveUp("song0000001"))
        archived = listOf(track(FreeQuality.FLAC))
        find()

        assertTrue(finder.giveUp("song0000001"))
        assertNull(find())
        assertFalse("only once, so that YouTube's errors are its own", finder.giveUp("song0000001"))
    }
}
