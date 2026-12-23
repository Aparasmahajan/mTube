package com.utube.core.extractor.account

import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.model.PageToken
import com.utube.core.extractor.model.VideoPage
import com.utube.core.extractor.model.VideoSummary
import com.utube.core.extractor.music.get
import com.utube.core.extractor.music.list
import com.utube.core.extractor.music.path
import com.utube.core.extractor.music.runs
import com.utube.core.extractor.music.string
import com.utube.core.extractor.music.text
import com.utube.core.extractor.music.thumbnails
import kotlin.math.roundToLong
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** A home-feed continuation token, wrapped in [PageToken]. */
internal class HomeContinuation(val token: String)

/** One page of the "All subscriptions" list. */
internal data class SubscriptionPage(val channels: List<SubscribedChannel>, val continuation: String?)

/**
 * Reads signed-in `WEB` responses: the account switcher's identity list and the home feed.
 *
 * The home feed mixes two generations of item layouts (`videoRenderer` and the newer
 * `lockupViewModel`), Shorts shelves, playlists/mixes and ad slots. Videos and Shorts are kept;
 * ads, mixes and other promotions are dropped.
 */
internal object AccountParser {

    /** `account/accounts_list`: each section is one Google account, in `authuser` order. */
    fun identities(json: JsonElement): List<YouTubeIdentity> {
        val sections = json.path("actions", 0, "getMultiPageMenuAction", "menu", "multiPageMenuRenderer", "sections").list
            .mapNotNull { it["accountSectionListRenderer"] }
        return sections.flatMapIndexed { authUser, section ->
            val email = section.path("header", "googleAccountHeaderRenderer", "email").text()
            section["contents"].list
                .flatMap { it.path("accountItemSectionRenderer", "contents").list }
                .mapNotNull { it["accountItem"] }
                .mapNotNull { item -> identity(item, authUser, email) }
        }
    }

    private fun identity(item: JsonElement, authUser: Int, email: String?): YouTubeIdentity? {
        val name = item["accountName"].text() ?: return null
        val tokens = item.path("serviceEndpoint", "selectActiveIdentityEndpoint", "supportedTokens").list
        val state = tokens.firstNotNullOfOrNull { it["accountStateToken"] }
        return YouTubeIdentity(
            name = name,
            handle = item["channelHandle"].text() ?: item["accountByline"].text()?.takeIf { it.startsWith("@") },
            email = email,
            avatars = item.path("accountPhoto", "thumbnails").thumbnails(),
            authUser = authUser,
            pageId = tokens.firstNotNullOfOrNull { it.path("pageIdToken", "pageId").string },
            hasChannel = item["hasChannel"].bool ?: state["hasChannel"].bool ?: false,
            isSelected = item["isSelected"].bool ?: false,
        )
    }

    /**
     * `browse` with `FEchannels`, or one of its continuations: `channelRenderer`s in an expanded
     * shelf, then a `continuationItemRenderer` for the next page. Both are searched for anywhere
     * in the response, since the wrapping renderers have changed over the years.
     */
    fun subscriptions(json: JsonElement): SubscriptionPage {
        if (InnerTubeWebClient.isLoggedOut(json)) throw ExtractorException.SignedOut()
        val channels = json.findAll("channelRenderer").mapNotNull { node ->
            val id = node["channelId"].string ?: return@mapNotNull null
            val name = node["title"].text() ?: return@mapNotNull null
            SubscribedChannel(id, name, node.path("thumbnail", "thumbnails").thumbnails())
        }
        val token = json.findAll("continuationItemRenderer").firstNotNullOfOrNull {
            it.path("continuationEndpoint", "continuationCommand", "token").string
        }
        return SubscriptionPage(channels, token)
    }

    /** First page of `browse` with `FEwhat_to_watch`. */
    fun homeFeed(json: JsonElement): VideoPage {
        val grid = json.path("contents", "twoColumnBrowseResultsRenderer", "tabs").list
            .firstNotNullOfOrNull { it.path("tabRenderer", "content", "richGridRenderer", "contents") }
            ?: throw ExtractorException.ParsingFailed("No home feed grid in the response")
        return page(grid.list)
    }

    /** A continuation of the home feed. */
    fun homeFeedContinuation(json: JsonElement): VideoPage {
        val items = json["onResponseReceivedActions"].list.flatMap { action ->
            (action.path("appendContinuationItemsAction", "continuationItems") ?: action.path("reloadContinuationItemsCommand", "continuationItems")).list
        }
        return page(items)
    }

    private fun page(items: List<JsonElement>): VideoPage {
        val videos = mutableListOf<VideoSummary>()
        var token: String? = null
        fun visit(element: JsonElement) {
            element.path("continuationItemRenderer", "continuationEndpoint", "continuationCommand", "token").string?.let { token = it }
            element.path("richSectionRenderer", "content", "richShelfRenderer", "contents").list.forEach(::visit)
            val content = element.path("richItemRenderer", "content") ?: return
            item(content)?.let(videos::add)
        }
        items.forEach(::visit)
        return VideoPage(videos.distinctBy { it.id }, token?.let { PageToken(HomeContinuation(it)) })
    }

    /** One grid item, or null for ads, playlists and anything else that isn't a video. */
    fun item(content: JsonElement): VideoSummary? {
        content["videoRenderer"]?.let { return videoRenderer(it) }
        content["lockupViewModel"]?.let { return lockup(it) }
        content["shortsLockupViewModel"]?.let { return shortsLockup(it) }
        content["reelItemRenderer"]?.let { return reelItem(it) }
        return null
    }

    fun videoRenderer(node: JsonElement): VideoSummary? {
        val id = node["videoId"].string ?: return null
        val owner = (node["ownerText"] ?: node["longBylineText"] ?: node["shortBylineText"]).runs().firstOrNull()
        val badges = node["badges"].list.mapNotNull { it.path("metadataBadgeRenderer", "style").string }
        val overlays = node["thumbnailOverlays"].list.mapNotNull { it.path("thumbnailOverlayTimeStatusRenderer", "style").string }
        return VideoSummary(
            id = id,
            title = node["title"].text() ?: return null,
            channelName = owner["text"].string,
            channelId = owner.path("navigationEndpoint", "browseEndpoint", "browseId").string,
            thumbnails = node.path("thumbnail", "thumbnails").thumbnails(),
            durationSeconds = parseDuration(node["lengthText"].text()),
            viewCount = parseCount(node["viewCountText"].text()),
            uploadedText = node["publishedTimeText"].text(),
            isShort = false,
            isLive = badges.any { "LIVE" in it } || overlays.any { it == "LIVE" },
            isChannelVerified = node["ownerBadges"].list.any { "VERIFIED" in it.path("metadataBadgeRenderer", "style").string.orEmpty() },
            channelAvatars = node.path("channelThumbnailSupportedRenderers", "channelThumbnailWithLinkRenderer", "thumbnail", "thumbnails").thumbnails(),
        )
    }

    fun lockup(node: JsonElement): VideoSummary? {
        if (node["contentType"].string != "LOCKUP_CONTENT_TYPE_VIDEO") return null
        val id = node["contentId"].string ?: return null
        val meta = node.path("metadata", "lockupMetadataViewModel")
        val rows = meta.path("metadata", "contentMetadataViewModel", "metadataRows").list
        val avatar = meta.path("image", "decoratedAvatarViewModel")

        // Classify every part, whatever row it's in: some cards put [views, age] in the first row
        // (or the only one), so "first row = channel" mislabels the views and loses the age.
        var views: Long? = null
        var uploaded: String? = null
        var channelPart: JsonElement? = null
        rows.flatMap { it["metadataParts"].list }.forEach { part ->
            val content = part.path("text", "content").string ?: return@forEach
            val label = part["accessibilityLabel"].string ?: content
            when {
                label.endsWith(" ago") || content.endsWith(" ago") -> uploaded = uploaded ?: label
                "view" in label || "watching" in label -> views = views ?: parseCount(content)
                else -> channelPart = channelPart ?: part
            }
        }
        val badges = node["contentImage"].findAll("thumbnailBadgeViewModel")
        val badgeTexts = badges.mapNotNull { it["text"].string }
        return VideoSummary(
            id = id,
            title = meta.path("title", "content").string ?: return null,
            channelName = channelPart.path("text", "content").string
                ?: avatar["a11yLabel"].string?.removePrefix("Go to channel ")?.takeIf { it.isNotBlank() },
            channelId = avatar.path("rendererContext", "commandContext", "onTap", "innertubeCommand", "browseEndpoint", "browseId").string
                ?: channelPart.path("text", "commandRuns", 0, "onTap", "innertubeCommand", "browseEndpoint", "browseId").string,
            thumbnails = node.path("contentImage", "thumbnailViewModel", "image", "sources").thumbnails(),
            durationSeconds = badgeTexts.firstNotNullOfOrNull(::parseDuration),
            viewCount = views,
            uploadedText = uploaded,
            isShort = false,
            isLive = badgeTexts.any { it.equals("LIVE", ignoreCase = true) } || badges.any { "LIVE" in it["badgeStyle"].string.orEmpty() },
            isChannelVerified = channelPart.path("text", "attachmentRuns").list.any { run ->
                run.findAll("clientResource").any { it["imageName"].string in VERIFIED_ICONS }
            },
            channelAvatars = avatar.path("avatar", "avatarViewModel", "image", "sources").thumbnails(),
        )
    }

    fun shortsLockup(node: JsonElement): VideoSummary? {
        val id = node.path("onTap", "innertubeCommand", "reelWatchEndpoint", "videoId").string
            ?: node["entityId"].string?.removePrefix("shorts-shelf-item-")
            ?: return null
        return shortVideo(
            id = id,
            title = node.path("overlayMetadata", "primaryText", "content").string ?: return null,
            // "2.9M views", or since 2026 "2.9M views · 1mo ago" in a second row.
            viewsText = node.path("overlayMetadata", "secondaryText", "content").string
                ?: node.path("overlayMetadata", "secondRow", "metadataParts", 0, "text", "content").string,
            thumbnails = node.path("thumbnail", "sources")
                ?: node.path("thumbnailViewModel", "thumbnailViewModel", "image", "sources"),
        )
    }

    private fun reelItem(node: JsonElement): VideoSummary? {
        return shortVideo(
            id = node["videoId"].string ?: return null,
            title = node["headline"].text() ?: return null,
            viewsText = node["viewCountText"].text(),
            thumbnails = node.path("thumbnail", "thumbnails"),
        )
    }

    private fun shortVideo(id: String, title: String, viewsText: String?, thumbnails: JsonElement?) = VideoSummary(
        id = id,
        title = title,
        channelName = null,
        channelId = null,
        thumbnails = thumbnails.thumbnails(),
        durationSeconds = null,
        viewCount = parseCount(viewsText),
        uploadedText = null,
        isShort = true,
        isLive = false,
        isChannelVerified = false,
    )

    private val VERIFIED_ICONS = setOf("CHECK_CIRCLE_FILLED", "CHECK_CIRCLE_THICK", "AUDIO_BADGE", "OFFICIAL_ARTIST_BADGE")
}

/** "12:34" or "1:02:03" in seconds; null for anything else ("LIVE", "SHORTS"). */
internal fun parseDuration(text: String?): Long? {
    val parts = text?.trim()?.split(':') ?: return null
    if (parts.size !in 2..3 || parts.any { it.isEmpty() || !it.all(Char::isDigit) }) return null
    return parts.fold(0L) { total, part -> total * 60 + part.toLong() }
}

/** English view counts: "15,307,148 views", "1.1B", "2.4M views", "31,540 watching", "No views". */
internal fun parseCount(text: String?): Long? {
    val value = text?.trim()?.lowercase() ?: return null
    if (value.startsWith("no ")) return 0
    val match = COUNT.find(value) ?: return null
    val number = match.groupValues[1].replace(",", "").toDoubleOrNull() ?: return null
    val multiplier = when (match.groupValues[2]) {
        "k" -> 1e3
        "m" -> 1e6
        "b" -> 1e9
        else -> 1.0
    }
    return (number * multiplier).roundToLong()
}

private val COUNT = Regex("""^([\d.,]+)\s*([kmb])?\b""")

private val JsonElement?.bool: Boolean? get() = (this as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toBooleanStrictOrNull()

/** Every value under [key], at any depth. */
internal fun JsonElement?.findAll(key: String): List<JsonElement> {
    val found = mutableListOf<JsonElement>()
    fun walk(node: JsonElement?) {
        when (node) {
            is JsonObject -> node.forEach { (k, v) -> if (k == key) found += v else walk(v) }
            is JsonArray -> node.forEach(::walk)
            else -> Unit
        }
    }
    walk(this)
    return found
}
