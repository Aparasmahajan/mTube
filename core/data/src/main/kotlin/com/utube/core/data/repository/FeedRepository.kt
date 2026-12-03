package com.utube.core.data.repository

import com.utube.core.extractor.VideoExtractor
import com.utube.core.extractor.model.FeedKind
import com.utube.core.extractor.model.PageToken
import com.utube.core.extractor.model.VideoPage
import javax.inject.Inject

/** Public, account-free feeds for the home screen. Phase 4 adds the local subscription feed. */
interface FeedRepository {
    suspend fun feed(kind: FeedKind): VideoPage
    suspend fun feedMore(page: PageToken): VideoPage
}

internal class DefaultFeedRepository @Inject constructor(
    private val extractor: VideoExtractor,
) : FeedRepository {
    override suspend fun feed(kind: FeedKind) = extractor.feed(kind)
    override suspend fun feedMore(page: PageToken) = extractor.feedMore(page)
}
