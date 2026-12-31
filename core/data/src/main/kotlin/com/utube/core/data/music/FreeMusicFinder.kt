package com.utube.core.data.music

import android.util.Log
import com.utube.core.data.io.SongMatcher
import com.utube.core.data.model.ImportSong
import com.utube.core.data.repository.UserPreferencesRepository
import com.utube.core.extractor.music.ArtistCredit
import com.utube.core.extractor.music.MusicItem
import com.utube.core.integrations.ArchiveClient
import com.utube.core.integrations.FreeTrack
import com.utube.core.integrations.JamendoClient
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first

/**
 * Looks for songs in free catalogues, where some are lossless or 320 kbps; YouTube has neither. Only while
 * the listener wants that. The same recording or nothing: title, artist and length all have to agree.
 */
@Singleton
class FreeMusicFinder internal constructor(
    private val preferences: UserPreferencesRepository,
    private val archive: suspend (artist: String) -> List<FreeTrack>,
    private val jamendo: suspend (clientId: String, title: String, artist: String) -> List<FreeTrack>,
) {
    @Inject
    constructor(preferences: UserPreferencesRepository, archive: ArchiveClient, jamendo: JamendoClient) :
        this(preferences, archive::tracks, jamendo::tracks)

    /** What was found by YouTube id, best first; empty when there's nothing. */
    private val known = ConcurrentHashMap<String, List<FreeTrack>>()

    /** Songs whose files wouldn't play. */
    private val refused = ConcurrentHashMap.newKeySet<String>()

    /** The best file of a song, or null. [toSave]: only from sources that let apps keep a copy. */
    suspend fun find(videoId: String, title: String, artists: String, durationSeconds: Int?, toSave: Boolean = false): FreeTrack? {
        val prefs = preferences.preferences.first()
        // Without a length there's no telling a radio edit or a live recording from the song.
        if (!prefs.otherSources || durationSeconds == null || videoId in refused) return null
        val found = known[videoId] ?: lookUp(ImportSong(title, artists, durationSeconds), prefs.jamendoClientId)?.also {
            if (known.size > MAX_KNOWN) known.clear()
            known[videoId] = it
        }
        return found?.firstOrNull { !toSave || it.canSave }
    }

    /** The song's file didn't play: YouTube's is used from now on. False when it wasn't from here. */
    fun giveUp(videoId: String): Boolean = !known[videoId].isNullOrEmpty() && refused.add(videoId)

    /** Null when a source couldn't be asked, so that it's asked again another time. */
    private suspend fun lookUp(song: ImportSong, jamendoId: String): List<FreeTrack>? = coroutineScope {
        val artist = song.artists.split(",", "&", ";").first().trim()
        val answers = listOf(
            async { ask { archive(artist) } },
            async { if (jamendoId.isBlank()) emptyList() else ask { jamendo(jamendoId, song.title, artist) } },
        ).awaitAll()
        val matches = answers.filterNotNull().flatten().filter { it.isSameAs(song) }.sortedByDescending { it.quality }
        matches.takeIf { it.isNotEmpty() || null !in answers }
    }

    private suspend fun ask(request: suspend () -> List<FreeTrack>): List<FreeTrack>? = try {
        request()
    } catch (e: IOException) {
        Log.w("FreeMusic", "A free catalogue didn't answer: $e")
        null
    }

    private fun FreeTrack.isSameAs(song: ImportSong): Boolean {
        val length = durationSeconds ?: return false
        if (abs(length - checkNotNull(song.durationSeconds)) > SAME_LENGTH_S) return false
        return SongMatcher.isSure(song, MusicItem.Song(url, title, listOf(ArtistCredit(null, artists)), album = null, durationSeconds = length, thumbnails = emptyList()))
    }

    private companion object {
        const val SAME_LENGTH_S = 3
        const val MAX_KNOWN = 500
    }
}
