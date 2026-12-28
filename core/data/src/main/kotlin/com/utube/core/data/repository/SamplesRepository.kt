package com.utube.core.data.repository

import com.utube.core.data.db.MusicDao
import com.utube.core.extractor.music.MusicExtractor
import com.utube.core.extractor.music.MusicItem
import com.utube.core.extractor.music.MusicSearchFilter
import com.utube.core.extractor.music.artistsText
import com.utube.core.extractor.music.isEpisode
import javax.inject.Inject
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first

/** Music videos to sample a moment of, one after another, as in YouTube Music's Samples. */
interface SamplesRepository {
    /** More music videos, none of them in [listed]. Empty when nothing new was found. */
    suspend fun more(listed: Set<String> = emptySet()): List<MusicItem.Song>

    /** This one was on screen: it stays away for a while. */
    suspend fun markShown(videoId: String)
}

/**
 * YouTube Music gives its Samples only to its own apps. These come from the music videos of artists
 * played or liked lately, the radio of one of those videos (which plays videos too), and the new
 * music videos on Explore.
 */
internal class DefaultSamplesRepository(
    private val dao: MusicDao,
    private val music: MusicExtractor,
    private val memory: FeedMemoryRepository,
    private val random: Random,
) : SamplesRepository {

    @Inject
    constructor(dao: MusicDao, music: MusicExtractor, memory: FeedMemoryRepository) : this(dao, music, memory, Random.Default)

    override suspend fun more(listed: Set<String>): List<MusicItem.Song> {
        val artists = (dao.observeHistory(RECENT_SONGS).first() + dao.observeLiked().first().take(RECENT_SONGS))
            .map { it.toSong().artistsText }
            .filter { it.isNotBlank() }
            .distinct()
            .shuffled(random)
            .take(ARTISTS)
        var firstError: Exception? = null
        suspend fun attempt(block: suspend () -> List<MusicItem>): List<MusicItem.Song> = try {
            block().filterIsInstance<MusicItem.Song>().filter(::isSample)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (firstError == null) firstError = e
            emptyList()
        }

        val (searched, fresh) = coroutineScope {
            val searches = artists.map { artist ->
                async { attempt { music.search(artist, MusicSearchFilter.VIDEOS).sections.flatMap { it.items } }.take(PER_ARTIST) }
            }
            val explore = async { attempt { music.explore().sections.flatMap { it.items } }.shuffled(random) }
            searches.awaitAll() to explore.await()
        }
        val seed = (searched.flatten().ifEmpty { fresh }).randomOrNull(random)
        val radio = if (seed == null) emptyList() else attempt { music.queue(seed.videoId, null).tracks }

        val shown = memory.snapshot()
        val found = interleave(searched + listOf(radio, fresh)).distinctBy { it.videoId }.filter { it.videoId !in listed }
        val (old, new) = found.partition { shown.wasShown(it.videoId) }
        // Only the first page falls back on ones from before, so it's never empty.
        val result = if (new.isEmpty() && listed.isEmpty()) old else new
        if (result.isEmpty()) firstError?.let { throw it }
        return result
    }

    override suspend fun markShown(videoId: String) = memory.markShown(listOf(videoId))

    /** A music video of a song's length: no episodes, full concerts or loops. */
    private fun isSample(song: MusicItem.Song) =
        song.isVideo && !song.isEpisode && (song.durationSeconds ?: MIN_SECONDS) in MIN_SECONDS..MAX_SECONDS

    private companion object {
        const val RECENT_SONGS = 40
        const val ARTISTS = 3
        const val PER_ARTIST = 6
        const val MIN_SECONDS = 60
        const val MAX_SECONDS = 600
    }
}
