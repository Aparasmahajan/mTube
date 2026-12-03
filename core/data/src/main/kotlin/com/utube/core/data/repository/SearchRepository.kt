package com.utube.core.data.repository

import com.utube.core.extractor.VideoExtractor
import com.utube.core.extractor.model.PageToken
import com.utube.core.extractor.model.SearchFilter
import com.utube.core.extractor.model.SearchPage
import javax.inject.Inject

/** YouTube search. Phase 4 adds local search history here. */
interface SearchRepository {
    suspend fun search(query: String, filter: SearchFilter): SearchPage
    suspend fun searchMore(page: PageToken): SearchPage
    suspend fun suggestions(query: String): List<String>
}

internal class DefaultSearchRepository @Inject constructor(
    private val extractor: VideoExtractor,
) : SearchRepository {
    override suspend fun search(query: String, filter: SearchFilter) = extractor.search(query.trim(), filter)
    override suspend fun searchMore(page: PageToken) = extractor.searchMore(page)
    override suspend fun suggestions(query: String) = extractor.searchSuggestions(query.trim())
}
