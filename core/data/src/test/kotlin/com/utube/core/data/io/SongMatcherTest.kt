package com.utube.core.data.io

import com.utube.core.data.model.ImportSong
import com.utube.core.extractor.music.ArtistCredit
import com.utube.core.extractor.music.MusicItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SongMatcherTest {

    private fun song(title: String, artists: String, seconds: Int? = 200, isVideo: Boolean = false) =
        MusicItem.Song("$title/$artists", title, artists.split("; ").map { ArtistCredit(null, it) }, null, seconds, emptyList(), isVideo)

    private fun best(title: String, artists: String, seconds: Int?, vararg results: MusicItem.Song) =
        SongMatcher.best(ImportSong(title, artists, seconds), results.toList())

    private fun accepts(title: String, artists: String, seconds: Int?, result: MusicItem.Song) = assertEquals(result, best(title, artists, seconds, result))

    private fun refuses(title: String, artists: String, seconds: Int?, result: MusicItem.Song) = assertNull(best(title, artists, seconds, result))

    @Test
    fun theSameSong_writtenDifferently() {
        accepts("It's My Life - 1997 Remaster", "Talk Talk", 233, song("It’s My Life (1997 Remaster)", "Talk Talk", 233))
        accepts("Get Lucky (feat. Pharrell Williams)", "Daft Punk, Pharrell Williams", 369, song("Get Lucky", "Daft Punk", 370))
        accepts("Déjà Vu", "Beyoncé, JAY-Z", 240, song("Deja Vu", "Beyonce", 241))
        accepts("Strobe - Original Mix", "deadmau5", null, song("Strobe", "deadmau5", 634))
        accepts("Blinding Lights", "The Weeknd", null, song("Blinding Lights", "The Weeknd", null))
        accepts("तुम ही हो", "Arijit Singh", 262, song("तुम ही हो", "Arijit Singh", 262))
        accepts("江南", "JJ Lin", 268, song("江南", "林俊傑", 268))
        accepts("Kun Faya Kun", "A.R. Rahman, Javed Ali", 470, song("Kun Faya Kun (From \"Rockstar\")", "A. R. Rahman; Mohit Chauhan", 471))
    }

    @Test
    fun anotherSongOrRecording_isRefused() {
        refuses("Hello", "Adele", 295, song("Hello", "Lionel Richie", 251))
        refuses("Yellow", "The Weeknd", 200, song("Yellow", "The Beatles", 260))
        refuses("Eclipse", "Pink Floyd", 131, song("Brain Damage", "Pink Floyd", 131))
        refuses("Someone Like You", "Adele", 285, song("Someone Like You (Live)", "Adele", 285))
        refuses("Someone Like You", "Adele", 285, song("Someone Like You (Karaoke Version)", "Adele Karaoke", 285))
        refuses("Levitating", "Dua Lipa", 203, song("Levitating (Extended Mix)", "Dua Lipa", 360))
        refuses("Against All Odds", "Phil Collins", 206, song("Against All Odds", "Best Movie Soundtracks", 207))
        refuses("Total Eclipse of the Heart", "Bonnie Tyler", 267, song("Total Eclipse Of The Heart (Re-recorded / Remastered)", "Bonnie Tyler", 275))
        refuses("Love Story", "Taylor Swift", 235, song("Love Story (Taylor’s Version)", "Taylor Swift", 236))
        refuses("तुम ही हो", "Arijit Singh", 262, song("तेरी मेरी", "Arijit Singh", 262))
    }

    @Test
    fun theClosestOneWins_andASongOverItsVideo() {
        val studio = song("Wonderwall", "Oasis", 258)
        assertEquals(studio, best("Wonderwall", "Oasis", 259, song("Wonderwall (Live)", "Oasis", 259), song("Wonderwall", "Oasis", 301), studio))
        val live = song("Wonderwall (Live)", "Oasis", 301)
        assertEquals(live, best("Wonderwall - Live", "Oasis", 300, studio, live))
        assertEquals(studio, best("Wonderwall", "Oasis", 258, song("Oasis - Wonderwall (Official Video)", "Oasis", 258, isVideo = true), studio))
    }

    @Test
    fun aVideo_underAnyChannel() =
        accepts("Rare Song", "Small Band", 180, song("Small Band - Rare Song (Official Video)", "Some Channel", 185, isVideo = true))

    @Test
    fun theSearch_leavesOutExtras() {
        assertEquals("Get Lucky Daft Punk", SongMatcher.query(ImportSong("Get Lucky (feat. Pharrell Williams)", "Daft Punk")))
        assertEquals("It's My Life Talk Talk", SongMatcher.query(ImportSong("It's My Life - 1997 Remaster", "Talk Talk")))
        assertEquals("(Remastered) X", SongMatcher.query(ImportSong("(Remastered)", "X")))
    }
}
