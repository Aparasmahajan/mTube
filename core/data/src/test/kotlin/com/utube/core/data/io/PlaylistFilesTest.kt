package com.utube.core.data.io

import com.utube.core.data.model.ImportList
import com.utube.core.data.model.ImportSong
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PlaylistFilesTest {

    private fun read(text: String, name: String = "road_trip.csv") = PlaylistFiles.read(text.byteInputStream(), name)

    private val takeout = "Video ID,Playlist Video Creation Timestamp\n5NV6Rdv1a3I,2026-07-06T07:37:02+00:00\n4D7u5KF7SP8,2026-07-06T07:38:02+00:00\n"
    private val spotify = """
        {"playlists":[
          {"name":"Party","lastModifiedDate":"2026-01-01","items":[
            {"track":{"trackName":"One More Time","artistName":"Daft Punk","albumName":"Discovery","trackUri":"spotify:track:x"},"episode":null,"localTrack":null},
            {"track":null,"episode":{"episodeName":"A talk"},"localTrack":null},
            {"track":null,"episode":null,"localTrack":{"trackName":"My recording","artistName":""}}]},
          {"name":"Empty","items":[]}]}
    """.trimIndent()

    @Test
    fun takeout_inAnyLanguage() {
        val songs = listOf(ImportSong("", "", videoId = "5NV6Rdv1a3I"), ImportSong("", "", videoId = "4D7u5KF7SP8"))

        assertEquals(listOf(ImportList("Road trip", songs)), read(takeout, "Road trip-videos.csv"))
        assertEquals(songs, read(takeout.replace("Video ID", "Video-ID").replace("Playlist Video", "Zeitstempel"), "x.csv").single().songs)
        val old = "Playlist Id,Channel Id,Time Created\nPLabc,UCabc,2020\n\nVideo Id,Time Added\n5NV6Rdv1a3I,2020\n4D7u5KF7SP8,2020\n"
        assertEquals(songs, read(old).single().songs)
        assertEquals(listOf("5NV6Rdv1a3I"), read("Video ID,Time\n5NV6Rdv1a3I,2020").single().songs.map { it.videoId })
    }

    @Test
    fun spotifysOwnDownload() {
        val list = read(spotify, "Playlist1.json").single()

        assertEquals("Party", list.name)
        assertEquals(listOf(ImportSong("One More Time", "Daft Punk"), ImportSong("My recording", "")), list.songs)

        val liked = read("""{"tracks":[{"artist":"ABBA","album":"Arrival","track":"Dancing Queen","uri":"x"}],"albums":[]}""").single()
        assertEquals(ImportList("Liked songs", listOf(ImportSong("Dancing Queen", "ABBA"))), liked)
    }

    @Test
    fun exportifyCsv() {
        val csv = "\uFEFF\"Track URI\",\"Track Name\",\"Artist URI(s)\",\"Artist Name(s)\",\"Album Name\",\"Track Duration (ms)\"\r\n" +
            "\"spotify:track:x\",\"Hello, \"\"you\"\"\",\"spotify:artist:y\",\"One, Two\",\"Album\",\"225834\"\r\n"

        assertEquals(listOf(ImportList("road trip", listOf(ImportSong("Hello, \"you\"", "One, Two", 225)))), read(csv))
    }

    @Test
    fun aCsvOfSeveralPlaylists() {
        val csv = "Track name,Artist name,Album,Playlist name,Duration\nA,X,,First,3:05\nB,Y,,Second,185\nC,Z,,First,\n"

        val lists = read(csv)

        assertEquals(listOf("First", "Second"), lists.map { it.name })
        assertEquals(listOf(ImportSong("A", "X", 185), ImportSong("C", "Z")), lists.first().songs)
        assertEquals(185, lists.last().songs.single().durationSeconds)
    }

    @Test
    fun aWholeDownload_isLookedThrough() {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            fun add(name: String, text: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
            }
            add("Takeout/YouTube and YouTube Music/subscriptions/subscriptions.csv", "Channel Id,Channel Url,Channel Title\nUCabc,http://x,Someone\n")
            add("Takeout/YouTube and YouTube Music/playlists/playlists.csv", "Playlist ID,Playlist Title (Original)\nPLabc,Gym\n")
            add("Takeout/YouTube and YouTube Music/playlists/Gym-videos.csv", takeout)
            add("Spotify Account Data/Playlist1.json", spotify)
            add("Spotify Account Data/Identity.json", "{\"playlists\":[]}")
            add("video.mp4", "not text")
        }

        assertEquals(listOf("Gym", "Party"), PlaylistFiles.read(bytes.toByteArray().inputStream(), "takeout.zip").map { it.name })
    }

    @Test
    fun otherFiles_areRefused() {
        listOf("", "abc", "Channel Id,Channel Url,Channel Title\nUCabc,http://x,Someone", "{\"a\":1}", "{broken", "hello world, this is text").forEach { text ->
            assertThrows(text, PlaylistFiles.UnsupportedFormatException::class.java) { read(text) }
        }
    }
}
