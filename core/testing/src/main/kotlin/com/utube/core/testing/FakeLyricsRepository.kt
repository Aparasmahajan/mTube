package com.utube.core.testing

import com.utube.core.data.model.Lyrics
import com.utube.core.data.model.LyricsQuery
import com.utube.core.data.repository.LyricsRepository

/** Answers per video id: [Lyrics], null for "none", or a [Throwable] to throw. Unknown ids have none. */
class FakeLyricsRepository : LyricsRepository {
    val answers = mutableMapOf<String, Any?>()
    val queries = mutableListOf<LyricsQuery>()

    override suspend fun lyrics(query: LyricsQuery): Lyrics? {
        queries += query
        return when (val answer = answers[query.videoId]) {
            is Throwable -> throw answer
            else -> answer as Lyrics?
        }
    }
}
