package com.utube.core.data.repository

import com.utube.core.data.db.MusicDao
import com.utube.core.data.model.MusicPicks
import com.utube.core.extractor.music.MusicExtractor
import com.utube.core.extractor.music.MusicItem
import java.time.Duration
import javax.inject.Inject
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first

/** Home shelves from what's been played here, with other songs every time. */
interface MusicPicksRepository {
    /** Empty until something has been played or liked. */
    suspend fun picks(): MusicPicks
}

/**
 * Quick picks come from the radios of a few songs played or liked lately. The songs to start from
 * change each time, and songs offered or played in the last days are left out, so refreshing Home
 * brings something else.
 */
internal class DefaultMusicPicksRepository(
    private val dao: MusicDao,
    private val music: MusicExtractor,
    private val now: () -> Long,
    private val random: Random,
) : MusicPicksRepository {

    @Inject
    constructor(dao: MusicDao, music: MusicExtractor) : this(dao, music, System::currentTimeMillis, Random.Default)

    override suspend fun picks(): MusicPicks {
        val recent = dao.observeHistory(RECENT_SONGS).first().map { it.toSong() }
        val liked = dao.observeLiked().first().map { it.toSong() }
        val seeds = (recent.take(SEED_POOL) + liked.shuffled(random).take(SEED_POOL)).distinctBy { it.videoId }.shuffled(random).take(SEEDS)
        val often = dao.observeMostPlayed(plays = 2, limit = SPEED_DIAL).first().map { it.toSong() }
        val kept = dao.observeCollections().first().mapNotNull { it.toItem() }
        val speedDial = interleave(listOf(often, kept)).take(SPEED_DIAL).takeIf { it.size >= SPEED_DIAL_ROW }.orEmpty()
        if (seeds.isEmpty()) return MusicPicks(speedDial = speedDial)

        val radios = coroutineScope { seeds.map { async { radio(it) } }.map { it.await() } }
        val since = now() - REST.toMillis()
        val rested = dao.offeredOrPlayedSince(since).toSet()
        val disliked = dao.observeDislikedIds().first().toSet()
        val found = interleave(radios).distinctBy { it.videoId }.filter { it.videoId !in disliked }
        // Short of new songs, the ones shown before still beat an empty shelf.
        val picks = found.sortedBy { it.videoId in rested }.take(QUICK_PICKS)
        dao.insertNew(picks.map { it.toEntity() })
        dao.offered(picks.map { it.videoId }, now())
        dao.prune(since)
        return MusicPicks(quickPicks = picks, listenAgain = recent.filter { it.videoId !in disliked }.take(LISTEN_AGAIN), speedDial = speedDial)
    }

    /** One radio that won't load only makes the shelf less varied. */
    private suspend fun radio(seed: MusicItem.Song): List<MusicItem.Song> = try {
        music.queue(seed.videoId, null).tracks.filter { it.videoId != seed.videoId }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        emptyList()
    }

    private companion object {
        const val RECENT_SONGS = 40
        const val SEED_POOL = 15
        const val SEEDS = 3
        const val QUICK_PICKS = 20
        const val LISTEN_AGAIN = 20

        /** Three pages of three by three. */
        const val SPEED_DIAL = 27
        const val SPEED_DIAL_ROW = 3
        val REST: Duration = Duration.ofDays(3)
    }
}

/** The first of each list, then the second of each, and so on. */
internal fun <T> interleave(lists: List<List<T>>): List<T> =
    (0 until (lists.maxOfOrNull { it.size } ?: 0)).flatMap { index -> lists.mapNotNull { it.getOrNull(index) } }
