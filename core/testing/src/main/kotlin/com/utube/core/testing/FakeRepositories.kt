package com.utube.core.testing

import com.utube.core.data.repository.FeedRepository
import com.utube.core.data.repository.SearchRepository
import com.utube.core.data.repository.StreamRepository
import com.utube.core.extractor.model.FeedKind
import com.utube.core.extractor.model.PageToken
import com.utube.core.extractor.model.CaptionCue
import com.utube.core.extractor.model.ResolvedVideo
import com.utube.core.extractor.model.SubtitleTrack
import com.utube.core.extractor.model.SearchFilter
import com.utube.core.extractor.model.SearchPage
import com.utube.core.extractor.model.VideoPage
import kotlinx.coroutines.CompletableDeferred

/**
 * Answers from [results]; an entry may be a value or a [Throwable] to throw. Set [gate] to hold
 * calls until the test completes it.
 */
class FakeStreamRepository : StreamRepository {
    val results = mutableMapOf<String, ArrayDeque<Any>>()
    val calls = mutableListOf<Pair<String, Boolean>>()
    var gate: CompletableDeferred<Unit>? = null

    fun enqueue(videoId: String, vararg answers: Any) {
        results.getOrPut(videoId) { ArrayDeque() }.addAll(answers)
    }

    override suspend fun getVideo(videoId: String, refresh: Boolean): ResolvedVideo {
        calls += videoId to refresh
        gate?.await()
        val queue = results[videoId]
        val answer = if (queue != null && queue.size > 1) queue.removeFirst() else queue?.firstOrNull()
        return when (answer) {
            is Throwable -> throw answer
            is ResolvedVideo -> answer
            else -> testResolvedVideo(videoId)
        }
    }

    val captions = mutableMapOf<String, List<CaptionCue>>()

    /** By language. */
    override suspend fun captions(track: SubtitleTrack) = captions[track.language].orEmpty()
}

class FakeSearchRepository : SearchRepository {
    /** Pages returned for successive calls; each call takes the next one. */
    val pages = ArrayDeque<Any>()
    val queries = mutableListOf<Pair<String, SearchFilter>>()
    val suggestionsByQuery = mutableMapOf<String, List<String>>()
    val suggestionQueries = mutableListOf<String>()

    override suspend fun search(query: String, filter: SearchFilter): SearchPage {
        queries += query to filter
        return next()
    }

    override suspend fun searchMore(page: PageToken): SearchPage = next()

    override suspend fun suggestions(query: String): List<String> {
        suggestionQueries += query
        return suggestionsByQuery[query].orEmpty()
    }

    private fun next(): SearchPage = when (val answer = pages.removeFirstOrNull()) {
        is Throwable -> throw answer
        is SearchPage -> answer
        else -> SearchPage(emptyList(), null, null, false)
    }
}

class FakeFeedRepository : FeedRepository {
    val pages = mutableMapOf<FeedKind, ArrayDeque<Any>>()
    val morePages = ArrayDeque<Any>()
    val requested = mutableListOf<FeedKind>()

    fun enqueue(kind: FeedKind, vararg answers: Any) {
        pages.getOrPut(kind) { ArrayDeque() }.addAll(answers)
    }

    override suspend fun feed(kind: FeedKind): VideoPage {
        requested += kind
        return answer(pages[kind]?.removeFirstOrNull())
    }

    override suspend fun feedMore(page: PageToken): VideoPage = answer(morePages.removeFirstOrNull())

    private fun answer(value: Any?): VideoPage = when (value) {
        is Throwable -> throw value
        is VideoPage -> value
        else -> VideoPage(emptyList(), null)
    }
}

fun nextPageToken(): PageToken = PageToken(Any())
