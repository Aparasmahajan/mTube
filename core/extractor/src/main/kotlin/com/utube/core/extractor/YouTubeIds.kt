package com.utube.core.extractor

import java.net.URI

/** Parsing and building of YouTube video and channel identifiers. */
object YouTubeIds {

    private val VIDEO_ID = Regex("^[A-Za-z0-9_-]{11}$")
    private val CHANNEL_ID = Regex("^UC[A-Za-z0-9_-]{22}$")
    private val CHANNEL_PATH = Regex("/channel/(UC[A-Za-z0-9_-]{22})(?:[/?#]|$)")
    private val VIDEO_HOSTS = setOf(
        "youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com",
        "youtube-nocookie.com", "www.youtube-nocookie.com",
    )
    private val PATH_PREFIXES = listOf("/shorts/", "/embed/", "/live/", "/v/", "/e/")

    fun isVideoId(value: String): Boolean = VIDEO_ID.matches(value)

    fun isChannelId(value: String): Boolean = CHANNEL_ID.matches(value)

    /**
     * Returns the video id from a bare id or any common YouTube URL form
     * (watch, youtu.be, shorts, embed, live, music), or null if [input] isn't one.
     */
    fun extractVideoId(input: String): String? {
        val text = input.trim()
        if (isVideoId(text)) return text

        val uri = runCatching { URI(if ("://" in text) text else "https://$text") }.getOrNull() ?: return null
        val host = uri.host?.lowercase() ?: return null
        val path = uri.rawPath.orEmpty()

        val candidate = when {
            host == "youtu.be" -> path.removePrefix("/").substringBefore('/')
            host in VIDEO_HOSTS && path == "/watch" -> queryParam(uri.rawQuery, "v")
            host in VIDEO_HOSTS -> PATH_PREFIXES.firstOrNull { path.startsWith(it) }
                ?.let { path.removePrefix(it).substringBefore('/') }
            else -> null
        }
        return candidate?.takeIf(::isVideoId)
    }

    /** Returns the `UC…` channel id from a bare id or a `/channel/UC…` URL. Handles (@name) return null. */
    fun extractChannelId(input: String?): String? {
        val text = input?.trim().orEmpty()
        if (isChannelId(text)) return text
        if (text.startsWith("channel/")) return text.removePrefix("channel/").takeIf(::isChannelId)
        return CHANNEL_PATH.find(text)?.groupValues?.get(1)
    }

    /** Returns the `list=` parameter of a playlist or watch URL. */
    fun extractPlaylistId(url: String?): String? {
        val uri = runCatching { URI(url?.trim().orEmpty()) }.getOrNull() ?: return null
        return queryParam(uri.rawQuery, "list")?.takeIf { it.isNotBlank() }
    }

    fun watchUrl(videoId: String): String = "https://www.youtube.com/watch?v=$videoId"

    fun channelUrl(channelId: String): String = "https://www.youtube.com/channel/$channelId"

    private fun queryParam(rawQuery: String?, name: String): String? =
        rawQuery?.split('&')
            ?.firstOrNull { it.substringBefore('=') == name }
            ?.substringAfter('=', missingDelimiterValue = "")
}
