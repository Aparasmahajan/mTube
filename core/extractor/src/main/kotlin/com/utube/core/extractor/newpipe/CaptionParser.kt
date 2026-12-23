package com.utube.core.extractor.newpipe

import com.utube.core.extractor.model.CaptionCue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

/** Reads YouTube's `json3` caption format: events with a start, a duration and text segments. */
internal object CaptionParser {

    /** The caption [url] in the json3 format, whatever format it asked for. */
    fun json3Url(url: String): String {
        val base = url.replace(Regex("([?&])fmt=[^&]*&?"), "$1").trimEnd('&', '?')
        return base + (if ('?' in base) "&" else "?") + "fmt=json3"
    }

    fun parse(body: String): List<CaptionCue> {
        val root = Json.parseToJsonElement(body) as? JsonObject ?: return emptyList()
        return (root["events"] as? JsonArray).orEmpty().mapNotNull { element ->
            val event = element as? JsonObject ?: return@mapNotNull null
            val start = event.long("tStartMs") ?: return@mapNotNull null
            val duration = event.long("dDurationMs") ?: return@mapNotNull null
            val text = (event["segs"] as? JsonArray).orEmpty()
                .joinToString("") { ((it as? JsonObject)?.get("utf8") as? JsonPrimitive)?.content.orEmpty() }
                .trim()
            if (text.isEmpty()) null else CaptionCue(start, start + duration, text)
        }
    }

    private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull
}
