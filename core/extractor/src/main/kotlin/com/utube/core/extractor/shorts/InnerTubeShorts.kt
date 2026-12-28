package com.utube.core.extractor.shorts

import com.utube.core.extractor.account.AccountParser
import com.utube.core.extractor.account.InnerTubeWebClient
import com.utube.core.extractor.account.YouTubeCredentials
import com.utube.core.extractor.account.findAll
import com.utube.core.extractor.model.PageToken
import com.utube.core.extractor.model.Thumbnail
import com.utube.core.extractor.model.VideoLink
import com.utube.core.extractor.model.VideoPage
import com.utube.core.extractor.model.VideoSummary
import com.utube.core.extractor.music.get
import com.utube.core.extractor.music.list
import com.utube.core.extractor.music.path
import com.utube.core.extractor.music.string
import com.utube.core.extractor.music.thumbnails
import java.util.Base64
import javax.inject.Inject
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * YouTube's own Shorts feed, as the website shows it: an endless sequence, about ten Shorts a page,
 * that can start from a video to follow its theme. With credentials it's the account's own feed,
 * otherwise a visitor's.
 */
internal class InnerTubeShorts @Inject constructor(private val client: InnerTubeWebClient) {

    private class ShortsContinuation(val token: String)

    /** The start of the feed, near [seedVideoId] when given. */
    suspend fun feed(seedVideoId: String?, credentials: YouTubeCredentials? = null): VideoPage {
        val params = if (seedVideoId != null) {
            seedParams(seedVideoId)
        } else {
            val start = client.post("reel/reel_item_watch", credentials) {
                put("params", "CA8%3D")
                put("inputType", "REEL_WATCH_INPUT_TYPE_SEEDLESS")
                put("disablePlayerResponse", true)
            }
            start["sequenceContinuation"].string ?: return VideoPage(emptyList(), null)
        }
        return parse(client.post("reel/reel_watch_sequence", credentials) { put("sequenceParams", params) })
    }

    suspend fun more(page: PageToken, credentials: YouTubeCredentials? = null): VideoPage {
        val continuation = requireNotNull(page.value as? ShortsContinuation) { "Not a Shorts page token" }
        return parse(client.post("reel/reel_watch_sequence", credentials) { put("continuation", continuation.token) })
    }

    /** The video its creator linked the Short to ("Related video"), if any. */
    suspend fun fullVideoOf(shortId: String): VideoLink? = parseFullVideo(
        client.post("reel/reel_item_watch", credentials = null) {
            putJsonObject("playerRequest") { put("videoId", shortId) }
            put("disablePlayerResponse", true)
        },
    )

    /** Shorts matching [query]; normal search results leave them out. */
    suspend fun search(query: String): List<VideoSummary> =
        client.post("search", credentials = null) { put("query", "$query shorts") }
            .findAll("shortsLockupViewModel")
            .mapNotNull(AccountParser::shortsLockup)
            .distinctBy { it.id }

    companion object {
        /** The website's parameter for "Shorts from this one on": a small protobuf around the id. */
        fun seedParams(videoId: String): String =
            Base64.getEncoder().encodeToString("\n\u000b$videoId*\u0002\u0018\u0006P\u0019h\u0000".toByteArray(Charsets.ISO_8859_1))

        fun parseFullVideo(json: JsonElement): VideoLink? = json["overlay"]
            ?.findAll("buttonViewModel")
            ?.map { it["buttonViewModel"] ?: it } // one wraps another of the same name
            ?.firstOrNull { it["accessibilityId"].string == "id.reel_multi_format_link" }
            ?.let { button ->
                VideoLink(
                    videoId = button.path("onTap", "innertubeCommand", "watchEndpoint", "videoId").string ?: return null,
                    title = button.path("titleFormatted", "content").string ?: button["accessibilityText"].string.orEmpty(),
                )
            }

        fun parse(json: JsonElement): VideoPage {
            val shorts = json["entries"].list.mapNotNull { entry ->
                val reel = entry.path("command", "reelWatchEndpoint")
                val id = reel["videoId"].string ?: return@mapNotNull null
                // Only the first few come with details; the rest are filled in when they're played.
                val details = reel.path("unserializedPrefetchData", "playerResponse", "videoDetails")
                VideoSummary(
                    id = id,
                    title = details["title"].string.orEmpty(),
                    channelName = details["author"].string,
                    channelId = details["channelId"].string,
                    thumbnails = reel.path("thumbnail", "thumbnails").thumbnails()
                        .ifEmpty { listOf(Thumbnail("https://i.ytimg.com/vi/$id/frame0.jpg", 720, 1280)) },
                    durationSeconds = details["lengthSeconds"].string?.toLongOrNull(),
                    viewCount = null,
                    uploadedText = null,
                    isShort = true,
                    isLive = false,
                    isChannelVerified = false,
                )
            }
            val token = json.path("continuationEndpoint", "continuationCommand", "token").string
            return VideoPage(shorts.distinctBy { it.id }, token?.let { PageToken(ShortsContinuation(it)) })
        }
    }
}
