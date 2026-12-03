package com.utube.core.extractor.music

import com.utube.core.extractor.model.Thumbnail
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

// Null-tolerant navigation over InnerTube JSON: every step may be missing.

internal operator fun JsonElement?.get(key: String): JsonElement? = (this as? JsonObject)?.get(key)

internal operator fun JsonElement?.get(index: Int): JsonElement? = (this as? JsonArray)?.getOrNull(index)

internal fun JsonElement?.path(vararg keys: Any): JsonElement? = keys.fold(this) { node, key ->
    when (key) {
        is String -> node[key]
        is Int -> node[key]
        else -> error("Path keys are String or Int")
    }
}

internal val JsonElement?.list: List<JsonElement> get() = (this as? JsonArray) ?: emptyList()

internal val JsonElement?.string: String? get() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

internal val JsonElement?.int: Int? get() = (this as? JsonPrimitive)?.intOrNull

/** The single renderer inside a wrapper like `{"musicShelfRenderer": {...}}`. */
internal fun JsonElement?.renderer(): Pair<String, JsonElement>? =
    (this as? JsonObject)?.entries?.firstOrNull()?.let { it.key to it.value }

/** A text object: `{"runs": [...]}` or `{"simpleText": "..."}`. */
internal fun JsonElement?.text(): String? =
    this["simpleText"].string ?: this["runs"].list.joinToString("") { it["text"].string.orEmpty() }.takeIf { it.isNotEmpty() }

internal fun JsonElement?.runs(): List<JsonElement> = this["runs"].list

internal fun JsonElement?.thumbnails(): List<Thumbnail> = list.mapNotNull { t ->
    val url = t["url"].string ?: return@mapNotNull null
    Thumbnail(url = if (url.startsWith("//")) "https:$url" else url, width = t["width"].int ?: 0, height = t["height"].int ?: 0)
}

/** Thumbnails under any of the renderers InnerTube wraps them in. */
internal fun JsonElement?.anyThumbnails(): List<Thumbnail> {
    val node = this ?: return emptyList()
    return (
        node.path("musicThumbnailRenderer", "thumbnail", "thumbnails")
            ?: node.path("croppedSquareThumbnailRenderer", "thumbnail", "thumbnails")
            ?: node.path("thumbnail", "thumbnails")
            ?: node["thumbnails"]
        ).thumbnails()
}
