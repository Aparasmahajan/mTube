package com.utube.core.data.repository

import com.utube.core.data.io.SongMatcher
import com.utube.core.data.model.ImportList
import com.utube.core.data.model.ImportProgress
import com.utube.core.data.model.ImportProgress.Status
import com.utube.core.data.model.ImportSong
import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.YouTubeIds
import com.utube.core.extractor.music.MusicExtractor
import com.utube.core.extractor.music.MusicItem
import com.utube.core.extractor.music.MusicSearchFilter
import com.utube.core.extractor.music.artistsText
import com.utube.core.integrations.SpotifyClient
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Brings playlists from elsewhere into the music library. One import at a time; it goes on when its page is left,
 * and waits to be resumed when the app was closed.
 */
interface PlaylistImporter {
    /** The import that's running, or whose result hasn't been put away yet. */
    val progress: StateFlow<ImportProgress?>

    /** The playlist behind a YouTube (Music) or Spotify link. Throws [LinkException] when there's none, or it can't be told. */
    suspend fun read(link: String): ImportList

    fun start(lists: List<ImportList>)

    fun pause()

    fun resume()

    /** Puts the result away. What has been imported stays. */
    fun close()
}

class LinkException(val reason: Reason, cause: Throwable? = null) : Exception(reason.name, cause) {
    enum class Reason { NOT_A_PLAYLIST_LINK, NOT_FOUND, NO_CONNECTION, REFUSED }
}

/** An import that isn't finished, kept on the phone so it can go on after the app was closed. */
@Serializable
internal data class UnfinishedImport(
    val lists: List<ImportList>,
    /** The playlists made so far, by the place of their list. */
    val playlistIds: Map<Int, Long> = emptyMap(),
    val progress: ImportProgress,
)

internal class ImportStore(private val file: File) {
    fun load(): UnfinishedImport? = runCatching { Json.decodeFromString<UnfinishedImport>(file.readText()) }.getOrNull()

    fun save(import: UnfinishedImport) {
        // Written beside it first: the app may be stopped halfway.
        val next = File(file.path + ".new")
        next.writeText(Json.encodeToString(import))
        next.renameTo(file)
    }

    fun clear() {
        file.delete()
    }
}

/**
 * Finding songs by name takes a search each, and YouTube turns away whoever searches like a robot (HTTP 403
 * or 429). So they go out one by one with a pause between them, and when it does refuse, the import stops
 * until the listener goes on with it.
 */
@Singleton
internal class DefaultPlaylistImporter(
    private val music: MusicExtractor,
    private val spotify: SpotifyClient,
    private val library: MusicLibraryRepository,
    private val store: ImportStore,
    private val scope: CoroutineScope,
) : PlaylistImporter {

    @Inject
    constructor(music: MusicExtractor, spotify: SpotifyClient, library: MusicLibraryRepository, store: ImportStore) :
        this(music, spotify, library, store, CoroutineScope(SupervisorJob() + Dispatchers.IO))

    private val _progress = MutableStateFlow<ImportProgress?>(null)
    override val progress = _progress.asStateFlow()

    /** Held by the [job] that's working: one that was cancelled may still be putting its last songs away. */
    private val working = Mutex()
    private var lists = emptyList<ImportList>()
    private var playlistIds = emptyMap<Int, Long>()
    private var job: Job? = null

    init {
        next {
            val unfinished = store.load() ?: return@next
            lists = unfinished.lists
            playlistIds = unfinished.playlistIds
            val progress = unfinished.progress
            _progress.compareAndSet(null, if (progress.status == Status.RUNNING) progress.copy(status = Status.PAUSED) else progress)
        }
    }

    private fun next(block: suspend () -> Unit) {
        job = scope.launch { working.withLock { block() } }
    }

    override suspend fun read(link: String): ImportList {
        val list = try {
            val onSpotify = SpotifyClient.parseLink(link)
            // Shared text may have a title around the link.
            val onYouTube = link.split(Regex("\\s+")).firstNotNullOfOrNull { YouTubeIds.extractPlaylistId(it) }
            when {
                onSpotify != null -> spotify.list(onSpotify)?.let { list ->
                    ImportList(list.name, list.tracks.map { ImportSong(it.title, it.artists, it.durationSeconds) }, list.isCutOff)
                }
                onYouTube != null -> youTube(onYouTube)
                else -> throw LinkException(LinkException.Reason.NOT_A_PLAYLIST_LINK)
            }
        } catch (e: IOException) {
            throw LinkException(LinkException.Reason.NO_CONNECTION, e)
        } catch (e: ExtractorException.Network) {
            val reason = if (e.httpCode == null) LinkException.Reason.NO_CONNECTION else if (e.isRefusal) LinkException.Reason.REFUSED else LinkException.Reason.NOT_FOUND
            throw LinkException(reason, e)
        } catch (e: ExtractorException) {
            throw LinkException(LinkException.Reason.NOT_FOUND, e)
        }
        return list?.takeIf { it.songs.isNotEmpty() } ?: throw LinkException(LinkException.Reason.NOT_FOUND)
    }

    private suspend fun youTube(id: String): ImportList {
        val page = music.playlist(id)
        val songs = page.tracks.toMutableList()
        var next = page.continuation
        var pages = 1
        while (next != null && pages++ < MAX_PAGES) {
            val more = music.playlistMore(next)
            songs += more.tracks
            next = more.continuation
        }
        return ImportList(page.title, songs.map { ImportSong(it.title, it.artistsText, it.durationSeconds, it.videoId, it) }, isCutOff = next != null)
    }

    override fun start(lists: List<ImportList>) {
        if (lists.isEmpty()) return
        job?.cancel()
        val first = ImportProgress(lists.first().name, 0, lists.sumOf { it.songs.size }, isCutOff = lists.any { it.isCutOff })
        _progress.value = first
        next {
            this.lists = lists
            playlistIds = emptyMap()
            // The one before may have counted its last songs in the meantime.
            update { first }
            save()
            work()
        }
    }

    override fun pause() {
        if (_progress.value?.status != Status.RUNNING) return
        job?.cancel()
        update { it.copy(status = Status.PAUSED) }
    }

    override fun resume() {
        val status = _progress.value?.status
        if (status == null || status == Status.RUNNING || status == Status.DONE) return
        update { it.copy(status = Status.RUNNING) }
        next { work() }
    }

    override fun close() {
        job?.cancel()
        _progress.value = null
        next { store.clear() }
    }

    private suspend fun work() {
        while (true) {
            val (place, songs) = nextSongs(_progress.value?.done ?: return) ?: break
            val list = lists[place]
            update { it.copy(name = list.name) }
            val found = try {
                find(songs)
            } catch (e: ExtractorException.Network) {
                update { it.copy(status = if (e.isRefusal) Status.REFUSED else Status.NO_CONNECTION) }
                return save()
            }
            // All or nothing, so going on after a pause neither skips songs nor counts them twice.
            withContext(NonCancellable) {
                val present = found.filterNotNull()
                if (present.isNotEmpty()) {
                    val id = playlistIds[place] ?: library.createPlaylist(list.name).also { playlistIds = playlistIds + (place to it) }
                    library.addToPlaylist(id, present)
                }
                val missing = songs.filterIndexed { index, _ -> found[index] == null }
                update {
                    it.copy(done = it.done + songs.size, added = it.added + present.size, missing = it.missing + missing, playlistIds = playlistIds.values.toList())
                }
                save()
            }
        }
        update { it.copy(status = Status.DONE) }
        store.clear()
    }

    private fun save() {
        _progress.value?.let { store.save(UnfinishedImport(lists, playlistIds, it)) }
    }

    /** The songs to go on with after the first [done], and the place of their list. Null at the end. */
    private fun nextSongs(done: Int): Pair<Int, List<ImportSong>>? {
        var start = done
        lists.forEachIndexed { place, list ->
            if (start < list.songs.size) {
                val rest = list.songs.subList(start, list.songs.size)
                // What took a search is put away at once: it shouldn't take another.
                return place to rest.take(KNOWN_AT_ONCE).takeWhile { it.song != null || it.videoId != null }.ifEmpty { rest.take(1) }
            }
            start -= list.songs.size
        }
        return null
    }

    /** Null after [close]: a batch may still be finishing then. */
    private fun update(change: (ImportProgress) -> ImportProgress) {
        while (true) {
            val now = _progress.value ?: return
            if (_progress.compareAndSet(now, change(now))) return
        }
    }

    private suspend fun find(songs: List<ImportSong>): List<MusicItem.Song?> {
        val wanted = songs.filter { it.song == null }.mapNotNull { it.videoId }
        val byId = if (wanted.isEmpty()) emptyMap() else wanted.zip(retrying { music.songs(wanted) }).toMap()
        return songs.map { it.song ?: byId[it.videoId] ?: search(it) }
    }

    private suspend fun search(wanted: ImportSong): MusicItem.Song? {
        if (wanted.title.isEmpty()) return null
        val songs = results(wanted, MusicSearchFilter.SONGS)
        val best = SongMatcher.best(wanted, songs)
        if (best != null && SongMatcher.isSure(wanted, best)) return best
        // Some recordings were only ever uploaded as a video.
        return SongMatcher.best(wanted, songs + results(wanted, MusicSearchFilter.VIDEOS))
    }

    private suspend fun results(wanted: ImportSong, filter: MusicSearchFilter): List<MusicItem.Song> {
        delay(BETWEEN_SEARCHES_MS)
        return try {
            retrying { music.search(SongMatcher.query(wanted), filter) }.sections.flatMap { it.items }.filterIsInstance<MusicItem.Song>()
        } catch (e: ExtractorException.ParsingFailed) {
            emptyList()
        } catch (e: ExtractorException.Network) {
            // One song YouTube can't make sense of shouldn't hold up the others.
            if (e.isAboutTheRequest) emptyList() else throw e
        }
    }

    private suspend fun <T> retrying(block: suspend () -> T): T {
        var tries = 0
        while (true) {
            try {
                return block()
            } catch (e: ExtractorException.Network) {
                if (e.isAboutTheRequest) throw e
                // Asking again soon after a refusal only makes it last.
                val waits = if (e.isRefusal) AFTER_REFUSAL_MS else AFTER_FAILURE_MS
                delay(waits.getOrNull(tries++) ?: throw e)
            }
        }
    }

    private val ExtractorException.Network.isRefusal get() = httpCode == 403 || httpCode == 429

    private val ExtractorException.Network.isAboutTheRequest get() = httpCode == 400 || httpCode == 404

    private companion object {
        /** Added to the library together. */
        const val KNOWN_AT_ONCE = 50

        const val BETWEEN_SEARCHES_MS = 1_500L
        val AFTER_FAILURE_MS = listOf(1_000L, 4_000L)
        val AFTER_REFUSAL_MS = listOf(30_000L)

        /** Of a hundred songs each. */
        const val MAX_PAGES = 50
    }
}
