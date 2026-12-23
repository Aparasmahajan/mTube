package com.utube.core.extractor

import com.utube.core.extractor.account.InnerTubeWebClient
import com.utube.core.extractor.newpipe.NewPipeInitializer
import com.utube.core.extractor.newpipe.NewPipeStreamSource
import com.utube.core.extractor.newpipe.NewPipeVideoExtractor
import com.utube.core.extractor.newpipe.OkHttpDownloader
import com.utube.core.extractor.related.InnerTubeRelated
import com.utube.core.extractor.shorts.InnerTubeShorts
import com.utube.core.extractor.stream.FallbackStreamResolver
import kotlinx.coroutines.Dispatchers
import okhttp3.OkHttpClient

/**
 * Builds a [VideoExtractor] without Hilt, for tests in other modules and command-line tools
 * (Phase 8 measurements). The app gets its instance through Hilt.
 */
object VideoExtractors {
    fun create(client: OkHttpClient): VideoExtractor {
        val initializer = NewPipeInitializer(OkHttpDownloader(client))
        val web = InnerTubeWebClient(client, Dispatchers.IO)
        return NewPipeVideoExtractor(
            initializer,
            FallbackStreamResolver(listOf(NewPipeStreamSource(initializer, Dispatchers.IO))),
            InnerTubeShorts(web),
            InnerTubeRelated(web),
            Dispatchers.IO,
        )
    }
}
