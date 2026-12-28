package com.utube.core.testing

import androidx.media3.common.Player
import com.utube.core.extractor.model.ResolvedVideo
import com.utube.core.player.ShortsPlayers
import java.lang.reflect.Proxy

/** Two slots, like the real one; [playing] is the Short that would be heard. */
class FakeShortsPlayers : ShortsPlayers {
    override var onError: ((videoId: String) -> Unit)? = null
    override var speed = 1f
    val prepared = mutableListOf<String>()
    val parts = mutableMapOf<String, LongRange>()
    val loaded = linkedMapOf<String, Player>()
    var playing: String? = null
    var releases = 0

    override fun playerFor(videoId: String): Player? = loaded[videoId]

    override fun prepare(video: ResolvedVideo, keep: Set<String>, part: LongRange?): Player {
        val id = video.details.id
        part?.let { parts[id] = it }
        prepared += id
        if (id !in loaded && loaded.size == 2) loaded.remove(loaded.keys.firstOrNull { it !in keep } ?: loaded.keys.first())
        return loaded.getOrPut(id) { idlePlayer() }
    }

    override fun play(videoId: String) {
        playing = videoId.takeIf { it in loaded }
    }

    override fun release() {
        loaded.clear()
        playing = null
        releases++
    }
}

/** A player that does nothing: every getter answers zero, false or null. */
fun idlePlayer(): Player = Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) { proxy, method, args ->
    when (method.name) {
        "equals" -> proxy === args[0]
        "hashCode" -> System.identityHashCode(proxy)
        "toString" -> "idlePlayer"
        else -> when (method.returnType) {
            Boolean::class.javaPrimitiveType -> false
            Int::class.javaPrimitiveType -> 0
            Long::class.javaPrimitiveType -> 0L
            Float::class.javaPrimitiveType -> 0f
            else -> null
        }
    }
} as Player
