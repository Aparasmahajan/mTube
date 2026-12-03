package com.utube.core.data.io

import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class WatchHistoryFilesTest {

    private val channel = "UC" + "a".repeat(22)

    @Test
    fun json_readsVideosAndSkipsAdsMusicAndRemovedVideos() {
        val json = """
            [{"header":"YouTube","title":"Watched Kotlin in 100 Seconds","titleUrl":"https://www.youtube.com/watch?v=xT8oP0wy-A0",
              "subtitles":[{"name":"Fireship","url":"https://www.youtube.com/channel/$channel"}],"time":"2026-11-30T10:00:00.123Z","products":["YouTube"]},
             {"header":"YouTube","title":"Watched An ad","titleUrl":"https://www.youtube.com/watch?v=AAAAAAAAAAA",
              "time":"2026-11-30T09:00:00Z","details":[{"name":"From Google Ads"}]},
             {"header":"YouTube Music","title":"Watched A song","titleUrl":"https://www.youtube.com/watch?v=BBBBBBBBBBB","time":"2026-11-30T08:00:00Z"},
             {"header":"YouTube","title":"Watched https://www.youtube.com/watch?v=CCCCCCCCCCC","titleUrl":"https://www.youtube.com/watch?v=CCCCCCCCCCC","time":"2026-11-30T07:00:00Z"},
             {"header":"YouTube","title":"Watched a video that has been removed","time":"2026-11-30T06:00:00Z"},
             {"header":"YouTube","title":"Watched Kotlin in 100 Seconds","titleUrl":"https://www.youtube.com/watch?v=xT8oP0wy-A0","time":"2026-10-01T10:00:00Z"}]
        """.trimIndent()

        val watches = WatchHistoryFiles.parse(json)

        assertEquals(1, watches.size)
        val watch = watches.single()
        assertEquals("xT8oP0wy-A0", watch.videoId)
        assertEquals("Kotlin in 100 Seconds", watch.title)
        assertEquals("Fireship", watch.channelName)
        assertEquals(channel, watch.channelId)
        assertEquals("the latest of repeated watches", Instant.parse("2026-11-30T10:00:00.123Z"), watch.watchedAt)
    }

    @Test
    fun html_readsTitlesChannelsAndEnglishDates() {
        val html = """
            <html><body><div class="mdl-grid">
            <div class="outer-cell mdl-cell mdl-cell--12-col mdl-shadow--2dp"><div class="mdl-grid"><div class="header-cell mdl-cell mdl-cell--12-col"><p class="mdl-typography--title">YouTube<br></p></div>
            <div class="content-cell mdl-cell mdl-cell--6-col mdl-typography--body-1">Watched&nbsp;<a href="https://www.youtube.com/watch?v=xT8oP0wy-A0">Rock &amp; Roll &quot;Live&quot;</a><br><a href="https://www.youtube.com/channel/$channel">Fireship</a><br>Nov 30, 2026, 3:30:00${' '}PM IST<br></div></div></div>
            <div class="outer-cell mdl-cell mdl-cell--12-col mdl-shadow--2dp"><div class="mdl-grid"><div class="header-cell mdl-cell mdl-cell--12-col"><p class="mdl-typography--title">YouTube<br></p></div>
            <div class="content-cell mdl-cell mdl-cell--6-col mdl-typography--body-1">Watched&nbsp;<a href="https://www.youtube.com/watch?v=AAAAAAAAAAA">Buy now</a><br>Nov 30, 2026, 3:00:00 PM IST<br></div>
            <div class="content-cell mdl-cell mdl-cell--12-col mdl-typography--caption"><b>Details:</b><br>&emsp;From Google Ads<br></div></div></div>
            <div class="outer-cell mdl-cell mdl-cell--12-col mdl-shadow--2dp"><div class="mdl-grid"><div class="header-cell mdl-cell mdl-cell--12-col"><p class="mdl-typography--title">YouTube<br></p></div>
            <div class="content-cell mdl-cell mdl-cell--6-col mdl-typography--body-1">Angesehen&nbsp;<a href="https://www.youtube.com/watch?v=DDDDDDDDDDD">Ohne Kanal</a><br>30.11.2026, 14:00:00 MEZ<br></div></div></div>
            </div></body></html>
        """.trimIndent()
        val zone = ZoneId.of("Asia/Kolkata")
        val now = Instant.parse("2026-12-03T00:00:00Z")

        val watches = WatchHistoryFiles.parse(html, zone, now)

        assertEquals(listOf("DDDDDDDDDDD", "xT8oP0wy-A0"), watches.map { it.videoId })
        val english = watches.single { it.videoId == "xT8oP0wy-A0" }
        assertEquals("Rock & Roll \"Live\"", english.title)
        assertEquals("Fireship", english.channelName)
        assertEquals(channel, english.channelId)
        assertEquals(Instant.parse("2026-11-30T10:00:00Z"), english.watchedAt)

        val german = watches.single { it.videoId == "DDDDDDDDDDD" }
        assertNull(german.channelId)
        assertEquals("unreadable dates fall back to file order", now.minusSeconds(2 * 60), german.watchedAt)
    }

    @Test
    fun keepsOnlyTheMostRecentEntries() {
        val start = Instant.parse("2020-01-01T00:00:00Z")
        val entries = (0 until WatchHistoryFiles.MAX_ENTRIES + 10).joinToString(",", "[", "]") { i ->
            val id = i.toString().padStart(11, '0')
            """{"header":"YouTube","title":"Watched $i","titleUrl":"https://www.youtube.com/watch?v=$id","time":"${start.plusSeconds(i.toLong())}"}"""
        }

        val watches = WatchHistoryFiles.parse(entries, ZoneOffset.UTC)

        assertEquals(WatchHistoryFiles.MAX_ENTRIES, watches.size)
        assertEquals((WatchHistoryFiles.MAX_ENTRIES + 9).toString(), watches.first().title)
    }

    @Test
    fun otherFiles_areRejected() {
        assertThrows(WatchHistoryFiles.UnsupportedFormatException::class.java) { WatchHistoryFiles.parse("Channel Id,Channel Url\n") }
        assertThrows(WatchHistoryFiles.UnsupportedFormatException::class.java) { WatchHistoryFiles.parse("[not json") }
    }
}
