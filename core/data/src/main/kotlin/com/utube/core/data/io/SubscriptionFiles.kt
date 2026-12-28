package com.utube.core.data.io

import com.utube.core.data.model.Subscription
import com.utube.core.data.repository.ChannelToFollow
import com.utube.core.extractor.YouTubeIds
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Subscription lists from other apps:
 * - Google Takeout: `YouTube and YouTube Music/subscriptions/subscriptions.csv`
 *   (`Channel Id,Channel Url,Channel Title`),
 * - NewPipe (and forks): the JSON from "Export subscriptions".
 * Export writes NewPipe's format, which most YouTube front-ends can import.
 */
object SubscriptionFiles {

    class UnsupportedFormatException : IllegalArgumentException("Not a Takeout CSV or NewPipe JSON subscription file")

    fun parse(content: String): List<ChannelToFollow> {
        val text = content.removePrefix("\uFEFF").trim()
        val channels = if (text.startsWith("{")) parseNewPipe(text) else parseTakeoutCsv(text)
        return channels.distinctBy { it.channelId }
    }

    fun exportNewPipe(subscriptions: List<Subscription>, appVersion: String): String {
        val json = buildJsonObject {
            put("app_version", appVersion)
            put("app_version_int", 0)
            put(
                "subscriptions",
                buildJsonArray {
                    subscriptions.forEach { sub ->
                        add(
                            buildJsonObject {
                                put("service_id", 0)
                                put("url", YouTubeIds.channelUrl(sub.channelId))
                                put("name", sub.name)
                            },
                        )
                    }
                },
            )
        }
        return Json { prettyPrint = true }.encodeToString(JsonObject.serializer(), json)
    }

    private fun parseNewPipe(text: String): List<ChannelToFollow> {
        val root = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull()
            ?: throw UnsupportedFormatException()
        val list = root["subscriptions"] as? JsonArray ?: throw UnsupportedFormatException()
        return list.mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            val service = item["service_id"]?.jsonPrimitive?.intOrNull ?: 0
            if (service != 0) return@mapNotNull null // 0 is YouTube in NewPipe
            val id = YouTubeIds.extractChannelId(item["url"]?.jsonPrimitive?.contentOrNull) ?: return@mapNotNull null
            ChannelToFollow(id, item["name"]?.jsonPrimitive?.contentOrNull?.ifBlank { null } ?: id)
        }
    }

    private fun parseTakeoutCsv(text: String): List<ChannelToFollow> {
        val rows = text.lineSequence().filter { it.isNotBlank() }.map(::csvFields).toList()
        if (rows.isEmpty()) throw UnsupportedFormatException()
        val header = rows.first().map { it.trim().lowercase() }
        val hasHeader = header.any { it.contains("channel") }
        val idColumn = header.indexOfFirst { it.contains("id") }.takeIf { hasHeader && it >= 0 } ?: 0
        val urlColumn = header.indexOfFirst { it.contains("url") }.takeIf { hasHeader && it >= 0 } ?: 1
        val titleColumn = header.indexOfFirst { it.contains("title") || it.contains("name") }.takeIf { hasHeader && it >= 0 } ?: 2
        val channels = rows.drop(if (hasHeader) 1 else 0).mapNotNull { fields ->
            val id = fields.getOrNull(idColumn)?.trim()?.takeIf(YouTubeIds::isChannelId)
                ?: YouTubeIds.extractChannelId(fields.getOrNull(urlColumn)?.trim())
                ?: return@mapNotNull null
            ChannelToFollow(id, fields.getOrNull(titleColumn)?.trim()?.ifBlank { null } ?: id)
        }
        if (channels.isEmpty() && !hasHeader) throw UnsupportedFormatException()
        return channels
    }

    /** One CSV line, with "quoted, fields" and doubled "" quotes. */
    private fun csvFields(line: String): List<String> {
        val fields = mutableListOf<String>()
        val current = StringBuilder()
        var quoted = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                quoted && c == '"' && line.getOrNull(i + 1) == '"' -> {
                    current.append('"')
                    i++
                }
                c == '"' -> quoted = !quoted
                c == ',' && !quoted -> {
                    fields += current.toString()
                    current.clear()
                }
                else -> current.append(c)
            }
            i++
        }
        fields += current.toString()
        return fields
    }
}
