package com.utube.core.extractor.related

import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.account.AccountParser
import com.utube.core.extractor.account.InnerTubeWebClient
import com.utube.core.extractor.account.findAll
import com.utube.core.extractor.model.VideoSummary
import com.utube.core.extractor.music.get
import com.utube.core.extractor.music.list
import com.utube.core.extractor.music.path
import javax.inject.Inject
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.put

/**
 * What YouTube puts next to a video for a visitor who isn't signed in: its mix (`RD<id>`) and its
 * related videos, from one request. Since 2026 visitors get a mix for music only, so the related
 * videos carry the rest.
 */
internal class InnerTubeRelated @Inject constructor(private val client: InnerTubeWebClient) {

    suspend fun around(videoId: String): List<VideoSummary> = parse(
        client.post("next", credentials = null) {
            put("videoId", videoId)
            put("playlistId", "RD$videoId")
        },
    )

    companion object {
        /** Mix and related videos in turn, so neither fills the top. */
        fun parse(json: JsonElement): List<VideoSummary> {
            val page = json.path("contents", "twoColumnWatchNextResults")
                ?: throw ExtractorException.ParsingFailed("No watch page in the response")
            val mix = page.path("playlist", "playlist", "contents").list
                .mapNotNull { item -> item["playlistPanelVideoRenderer"]?.let(AccountParser::videoRenderer) }
            val related = page["secondaryResults"].findAll("lockupViewModel").mapNotNull(AccountParser::lockup)
            return (0 until maxOf(mix.size, related.size))
                .flatMap { listOfNotNull(mix.getOrNull(it), related.getOrNull(it)) }
                .distinctBy { it.id }
        }
    }
}
