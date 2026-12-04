package com.utube.core.testing

import androidx.media3.common.Player
import com.utube.core.extractor.model.Thumbnail
import com.utube.core.extractor.music.AlbumPage
import com.utube.core.extractor.music.AlbumRef
import com.utube.core.extractor.music.ArtistCredit
import com.utube.core.extractor.music.ArtistPage
import com.utube.core.extractor.music.MusicExtractor
import com.utube.core.extractor.music.MusicHomePage
import com.utube.core.extractor.music.MusicItem
import com.utube.core.extractor.music.MusicLyrics
import com.utube.core.extractor.music.MusicPlaylistPage
import com.utube.core.extractor.music.MusicSearchFilter
import com.utube.core.extractor.music.MusicSearchPage
import com.utube.core.extractor.music.MusicSection
import com.utube.core.extractor.music.MusicSuggestions
import com.utube.core.extractor.music.QueuePage
import com.utube.core.extractor.music.TrackPage
import com.utube.core.player.music.MusicController
import com.utube.core.player.music.MusicPlayerState
import com.utube.core.player.music.MusicTrack
import com.utube.core.player.music.RepeatMode
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

fun testSong(id: String = "song0000001", title: String = "Song $id") = MusicItem.Song(
    videoId = id,
    title = title,
    artists = listOf(ArtistCredit("UC" + "a".repeat(22), "Artist")),
    album = AlbumRef("MPREb_album", "Album"),
    durationSeconds = 200,
    thumbnails = listOf(Thumbnail("https://lh3.googleusercontent.com/x=w60-h60-l90-rj", 60, 60)),
)

fun testAlbumPage(id: String = "MPREb_album") = AlbumPage(
    browseId = id,
    title = "Album",
    artists = listOf(ArtistCredit("UC" + "a".repeat(22), "Artist")),
    kindText = "Album",
    year = "2013",
    summary = "2 songs",
    description = null,
    thumbnails = emptyList(),
    playlistId = "OLAK5uy_album",
    tracks = listOf(testSong("song0000001"), testSong("song0000002")),
    sections = emptyList(),
)

/** Fake catalogue: set the pages you need; unset calls fail like a network error would. */
class FakeMusicExtractor : MusicExtractor {
    var homePage: MusicHomePage = MusicHomePage(listOf(MusicSection("Quick picks", listOf(testSong()))), null)
    var homeMorePage: MusicHomePage? = null
    var searchPages = mutableMapOf<MusicSearchFilter, MusicSearchPage>()
    var searchMorePage: MusicSearchPage? = null
    var suggestions = MusicSuggestions(emptyList(), emptyList())
    var albums = mutableMapOf<String, AlbumPage>()
    var artists = mutableMapOf<String, ArtistPage>()
    var playlists = mutableMapOf<String, MusicPlaylistPage>()
    var queuePage: QueuePage = QueuePage(emptyList(), null, null)
    var error: Throwable? = null
    val searches = mutableListOf<Pair<String, MusicSearchFilter>>()

    private fun check() = error?.let { throw it }

    override suspend fun home(): MusicHomePage = check().let { homePage }

    override suspend fun homeMore(continuation: String) = check().let { checkNotNull(homeMorePage) }

    override suspend fun suggestions(query: String) = check().let { suggestions }

    override suspend fun search(query: String, filter: MusicSearchFilter): MusicSearchPage {
        check()
        searches += query to filter
        return searchPages[filter] ?: MusicSearchPage(emptyList(), null)
    }

    override suspend fun searchMore(continuation: String) = check().let { checkNotNull(searchMorePage) }

    override suspend fun album(browseId: String) = check().let { albums.getValue(browseId) }

    override suspend fun artist(browseId: String) = check().let { artists.getValue(browseId) }

    override suspend fun playlist(browseId: String) = check().let { playlists.getValue(browseId) }

    var playlistMorePage = TrackPage(emptyList(), null)

    override suspend fun playlistMore(continuation: String) = check().let { playlistMorePage }

    override suspend fun queue(videoId: String?, playlistId: String?) = check().let { queuePage }

    override suspend fun queueMore(continuation: String) = check().let { QueuePage(emptyList(), null, null) }

    var lyrics = mutableMapOf<String, MusicLyrics>()
    val lyricsRequests = mutableListOf<String>()

    override suspend fun lyrics(videoId: String): MusicLyrics? {
        lyricsRequests += videoId
        check()
        return lyrics[videoId]
    }

    var loudness = mutableMapOf<String, Double>()

    override suspend fun loudnessDb(videoId: String): Double? = check().let { loudness[videoId] }
}

class FakeMusicController : MusicController {
    override val player: Player get() = error("No real player in unit tests")
    override val state = MutableStateFlow(MusicPlayerState())
    override val errors = MutableSharedFlow<String>(extraBufferCapacity = 4)

    val radios = mutableListOf<MusicTrack>()
    val queues = mutableListOf<Pair<String, String?>>()
    var position = 0L

    override fun play(tracks: List<MusicTrack>, startIndex: Int, shuffle: Boolean) =
        state.update { MusicPlayerState(queue = tracks, currentIndex = startIndex, isPlaying = true, shuffle = shuffle) }

    override fun startRadio(track: MusicTrack) {
        radios += track
        play(listOf(track))
        state.update { it.copy(isRadio = true) }
    }

    override fun playQueue(playlistId: String, videoId: String?, shuffle: Boolean) {
        queues += playlistId to videoId
    }

    override fun playNext(track: MusicTrack) = state.update { s ->
        s.copy(queue = s.queue.toMutableList().apply { add((s.currentIndex + 1).coerceAtMost(size), track) })
    }

    override fun addToQueue(tracks: List<MusicTrack>) = state.update { it.copy(queue = it.queue + tracks) }

    override fun skipTo(index: Int) = state.update { it.copy(currentIndex = index) }

    override fun removeAt(index: Int) = state.update { s -> s.copy(queue = s.queue.filterIndexed { i, _ -> i != index }) }

    override fun move(from: Int, to: Int) = state.update { s ->
        s.copy(queue = s.queue.toMutableList().apply { add(to, removeAt(from)) })
    }

    override fun togglePlayPause() = state.update { it.copy(isPlaying = !it.isPlaying) }

    override fun next() = state.update { it.copy(currentIndex = (it.currentIndex + 1).coerceAtMost(it.queue.lastIndex)) }

    override fun previous() = state.update { it.copy(currentIndex = (it.currentIndex - 1).coerceAtLeast(0)) }

    override fun seekTo(positionMs: Long) {
        position = positionMs
    }

    override fun toggleShuffle() = state.update { it.copy(shuffle = !it.shuffle) }

    override fun cycleRepeat() = state.update {
        it.copy(repeat = RepeatMode.entries[(it.repeat.ordinal + 1) % RepeatMode.entries.size])
    }

    override fun positionMs() = position

    override fun durationMs() = 200_000L

    override fun bufferedPositionMs() = position

    override fun stop() = state.update { MusicPlayerState() }
}
