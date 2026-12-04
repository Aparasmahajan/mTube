package com.utube.core.data.lyrics

import com.utube.core.data.model.LyricLine

/**
 * Reads LRC: `[mm:ss.xx] text` lines, several time tags per line (`[00:12.00][01:30.00] chorus`),
 * and an `[offset:±ms]` tag. Other tags (`[ar:…]`, `[ti:…]`) and untimed lines are ignored.
 */
internal object LrcParser {

    private val TIME = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val OFFSET = Regex("""^\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)

    fun parse(lrc: String): List<LyricLine> {
        // A positive offset shows lyrics earlier.
        val offset = lrc.lineSequence().firstNotNullOfOrNull { OFFSET.find(it.trim())?.groupValues?.get(1)?.toLongOrNull() } ?: 0
        val lines = mutableListOf<LyricLine>()
        for (raw in lrc.lineSequence()) {
            val line = raw.trim()
            var rest = 0
            val times = mutableListOf<Long>()
            while (true) {
                val match = TIME.matchAt(line, rest) ?: break
                val (minutes, seconds, fraction) = match.destructured
                val fractionMs = when (fraction.length) {
                    0 -> 0L
                    1 -> fraction.toLong() * 100
                    2 -> fraction.toLong() * 10
                    else -> fraction.toLong()
                }
                times += minutes.toLong() * 60_000 + seconds.toLong() * 1_000 + fractionMs
                rest = match.range.last + 1
            }
            if (times.isEmpty()) continue
            val text = line.substring(rest).trim()
            times.forEach { lines += LyricLine((it - offset).coerceAtLeast(0), text) }
        }
        return lines.sortedBy { it.startMs }
    }
}
