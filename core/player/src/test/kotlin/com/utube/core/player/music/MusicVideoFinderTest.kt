package com.utube.core.player.music

import com.utube.core.extractor.music.ArtistCredit
import com.utube.core.extractor.music.MusicItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MusicVideoFinderTest {

    private fun video(title: String, artist: String = "Daft Punk", seconds: Int? = 340) = MusicItem.Song(
        videoId = title, title = title, artists = listOf(ArtistCredit(null, artist)), album = null, durationSeconds = seconds,
        thumbnails = emptyList(), isVideo = true,
    )

    private val song = MusicTrack(
        videoId = "song", title = "Instant Crush (feat. Julian Casablancas)", artists = "Daft Punk, Julian Casablancas", artistId = null,
        album = null, albumId = null, artworkUrl = null, durationSeconds = 338, isVideo = false,
    )

    private fun picked(vararg candidates: MusicItem.Song, track: MusicTrack = song) = pickVideo(track, candidates.toList())?.title

    @Test
    fun takesTheOfficialVideo() {
        assertEquals("Daft Punk - Instant Crush (Video) ft. Julian Casablancas", picked(video("Daft Punk - Instant Crush (Video) ft. Julian Casablancas")))
        assertEquals("credited to a label", "Daft Punk - Instant Crush", picked(video("Daft Punk - Instant Crush", artist = "Some Records")))
    }

    @Test
    fun passesOverOtherVersionsAndOtherSongs() {
        assertNull(picked(video("Instant Crush (Live)")))
        assertNull(picked(video("Instant Crush - Cover")))
        assertNull(picked(video("Instant Crush", artist = "Somebody Else")))
        assertNull(picked(video("Get Lucky")))
        assertNull("an hour-long loop", picked(video("Instant Crush", seconds = 3_600)))
        assertEquals("Instant Crush", picked(video("Instant Crush (Remix)"), video("Instant Crush")))
    }

    @Test
    fun aLiveSong_mayHaveALiveVideo_andPartsOfWordsDontCount() {
        assertEquals("Alive (Live)", picked(video("Alive (Live)"), track = song.copy(title = "Alive (Live)")))
        assertNull("One is not Alone", picked(video("Alone"), track = song.copy(title = "One")))
        assertEquals("Alive", picked(video("Alive"), track = song.copy(title = "Alive")))
    }
}
