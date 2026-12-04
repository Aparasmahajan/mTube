package com.utube.core.data.lyrics

import com.utube.core.data.model.LyricLine
import com.utube.core.data.model.Lyrics
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put

/** A cached answer: lyrics, or a remembered "none" ([lyrics] null), saved at [savedAtMs]. */
internal data class CachedLyrics(val lyrics: Lyrics?, val savedAtMs: Long)

/**
 * One small JSON file per song in the app's cache directory, so lyrics open instantly the second
 * time and work offline. Android may clear it when storage runs low; that only costs a refetch.
 */
internal class LyricsCache(private val directory: File, private val dispatcher: CoroutineDispatcher) {

    suspend fun read(videoId: String): CachedLyrics? = withContext(dispatcher) {
        val file = file(videoId) ?: return@withContext null
        if (!file.exists()) return@withContext null
        try {
            decode(Json.parseToJsonElement(file.readText()).jsonObject)
        } catch (e: IOException) {
            null
        } catch (e: RuntimeException) {
            // Corrupt or from an older format: drop it and refetch.
            file.delete()
            null
        }
    }

    suspend fun write(videoId: String, entry: CachedLyrics) = withContext(dispatcher) {
        val file = file(videoId) ?: return@withContext
        try {
            directory.mkdirs()
            val temp = File(directory, "${file.name}.tmp")
            temp.writeText(encode(entry).toString())
            if (!temp.renameTo(file)) temp.delete()
        } catch (e: IOException) {
            // A cache miss next time is fine.
        }
    }

    /** Video ids are 11 URL-safe characters; anything else isn't used as a file name. */
    private fun file(videoId: String): File? =
        if (VIDEO_ID.matches(videoId)) File(directory, "$videoId.json") else null

    private fun encode(entry: CachedLyrics): JsonObject = buildJsonObject {
        put("version", FORMAT_VERSION)
        put("savedAt", entry.savedAtMs)
        val lyrics = entry.lyrics
        put("source", lyrics?.source)
        when (lyrics) {
            null -> put("kind", "none")
            is Lyrics.Instrumental -> put("kind", "instrumental")
            is Lyrics.Plain -> {
                put("kind", "plain")
                put("text", lyrics.text)
            }
            is Lyrics.Synced -> {
                put("kind", "synced")
                put(
                    "lines",
                    buildJsonArray {
                        lyrics.lines.forEach { line -> add(buildJsonArray { add(JsonPrimitive(line.startMs)); add(JsonPrimitive(line.text)) }) }
                    },
                )
            }
        }
    }

    private fun decode(json: JsonObject): CachedLyrics {
        require(json["version"]?.jsonPrimitive?.contentOrNull == FORMAT_VERSION.toString()) { "Unknown lyrics cache format" }
        val source = (json["source"] as? JsonPrimitive)?.contentOrNull
        val lyrics = when (val kind = json["kind"]?.jsonPrimitive?.contentOrNull) {
            "none" -> null
            "instrumental" -> Lyrics.Instrumental(source)
            "plain" -> Lyrics.Plain(requireNotNull(json["text"]?.jsonPrimitive?.contentOrNull), source)
            "synced" -> Lyrics.Synced(
                requireNotNull(json["lines"] as? JsonArray).map { line ->
                    val pair = line.jsonArray
                    LyricLine(pair[0].jsonPrimitive.long, pair[1].jsonPrimitive.content)
                },
                source,
            )
            else -> throw IllegalArgumentException("Unknown lyrics kind $kind")
        }
        return CachedLyrics(lyrics, requireNotNull(json["savedAt"]).jsonPrimitive.long)
    }

    private companion object {
        const val FORMAT_VERSION = 1
        val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
    }
}
