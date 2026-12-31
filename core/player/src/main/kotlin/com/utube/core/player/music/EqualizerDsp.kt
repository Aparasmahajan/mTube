package com.utube.core.player.music

import com.utube.core.data.model.EqualizerSettings
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** A second-order filter, by its normalized coefficients (from the Audio EQ Cookbook). */
internal class Biquad(val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double) {

    /** What it does to a tone of [hz], in decibels. */
    fun responseDb(hz: Double, sampleRate: Int): Double {
        val w = 2 * PI * hz / sampleRate
        fun magnitude(c0: Double, c1: Double, c2: Double) =
            hypot(c0 + c1 * cos(w) + c2 * cos(2 * w), c1 * sin(w) + c2 * sin(2 * w))
        return 20 * log10(magnitude(b0, b1, b2) / magnitude(1.0, a1, a2))
    }

    companion object {
        /** Raises or lowers what's around [hz] by [gainDb]; [q] is how narrowly. */
        fun peak(hz: Double, gainDb: Double, q: Double, sampleRate: Int): Biquad {
            val a = 10.0.pow(gainDb / 40)
            val w = 2 * PI * hz / sampleRate
            val alpha = sin(w) / (2 * q)
            val a0 = 1 + alpha / a
            return Biquad((1 + alpha * a) / a0, -2 * cos(w) / a0, (1 - alpha * a) / a0, -2 * cos(w) / a0, (1 - alpha / a) / a0)
        }

        /** Raises everything below [hz] by [gainDb]. */
        fun lowShelf(hz: Double, gainDb: Double, sampleRate: Int): Biquad {
            val a = 10.0.pow(gainDb / 40)
            val w = 2 * PI * hz / sampleRate
            val c = cos(w)
            val beta = 2 * sqrt(a) * sin(w) / sqrt(2.0)
            val a0 = (a + 1) + (a - 1) * c + beta
            return Biquad(
                a * ((a + 1) - (a - 1) * c + beta) / a0,
                2 * a * ((a - 1) - (a + 1) * c) / a0,
                a * ((a + 1) - (a - 1) * c - beta) / a0,
                -2 * ((a - 1) + (a + 1) * c) / a0,
                ((a + 1) + (a - 1) * c - beta) / a0,
            )
        }
    }
}

/**
 * One filter per band and one for the bass, always in the same place; null where there's nothing to do
 * or where [sampleRate] doesn't reach.
 */
private fun filters(gains: FloatArray, bassDb: Float, sampleRate: Int): List<Biquad?> =
    EqualizerSettings.BANDS_HZ.mapIndexed { band, hz ->
        if (gains[band] != 0f && hz < sampleRate * 0.45) Biquad.peak(hz.toDouble(), gains[band].toDouble(), BAND_Q, sampleRate) else null
    } + if (bassDb != 0f) Biquad.lowShelf(BASS_HZ, bassDb.toDouble(), sampleRate) else null

/** What the equalizer set like this does to a tone of [hz], in decibels; for drawing its curve. */
fun EqualizerSettings.responseDb(hz: Double): Float =
    filters(gains.toFloatArray(), bassBoost.toBassDb(), CURVE_RATE).sumOf { it?.responseDb(hz, CURVE_RATE) ?: 0.0 }.toFloat()

/**
 * The equalizer itself, on interleaved samples between -1 and 1.
 *
 * Changes glide in over a few hundredths of a second, so moving a slider doesn't crackle, and turning it
 * off is gliding to flat. Raised bands can go past full scale: half of the highest point of the curve is
 * taken off up front, and a limiter holds what still sticks out.
 */
internal class EqualizerDsp(private val sampleRate: Int, private val channels: Int) {

    private val gains = FloatArray(EqualizerSettings.BANDS_HZ.size)
    private var bassDb = 0f
    private var width = 0f
    private var preamp = 1f
    private var limit = 1f

    private var filters: List<Biquad?> = List(FILTERS) { null }

    /** Two values per filter and channel. */
    private val memory = DoubleArray(FILTERS * channels * 2)

    private val release = 1 - exp(-1.0 / (LIMITER_RELEASE_S * sampleRate)).toFloat()

    /** Set to do nothing, and done gliding there: samples can pass through as they are. */
    fun isFlat(settings: EqualizerSettings): Boolean =
        filters.all { it == null } && width == 0f && limit > 0.999f && preamp > 0.999f && settings.isNeutral

    fun reset() {
        memory.fill(0.0)
        limit = 1f
    }

    /** Applies [settings] to [frames] frames of [samples], in place. */
    fun process(samples: FloatArray, frames: Int, settings: EqualizerSettings) {
        var from = 0
        while (from < frames) {
            val count = minOf(BLOCK, frames - from)
            glideTo(settings)
            block(samples, from, count)
            from += count
        }
    }

    /** One step closer to [settings]. */
    private fun glideTo(settings: EqualizerSettings) {
        var changed = false
        fun step(current: Float, target: Float, nearEnough: Float): Float {
            if (current == target) return current
            changed = true
            val next = current + (target - current) * GLIDE
            return if (abs(target - next) < nearEnough) target else next
        }
        gains.indices.forEach { gains[it] = step(gains[it], if (settings.enabled) settings.gains[it] else 0f, 0.05f) }
        bassDb = step(bassDb, if (settings.enabled) settings.bassBoost.toBassDb() else 0f, 0.05f)
        width = step(width, if (settings.enabled && channels == 2) settings.surround / 100f * MAX_WIDTH else 0f, 0.005f)
        if (!changed) return
        filters = filters(gains, bassDb, sampleRate)
        val highest = PROBES_HZ.maxOf { hz -> filters.sumOf { it?.responseDb(hz, sampleRate) ?: 0.0 } }.coerceAtLeast(0.0)
        preamp = 10.0.pow(-highest * HEADROOM / 20).toFloat()
    }

    private fun block(samples: FloatArray, from: Int, count: Int) {
        for (channel in 0 until channels) {
            filters.forEachIndexed { index, filter ->
                val at = (index * channels + channel) * 2
                if (filter == null) {
                    memory[at] = 0.0
                    memory[at + 1] = 0.0
                    return@forEachIndexed
                }
                var z1 = memory[at]
                var z2 = memory[at + 1]
                var i = from * channels + channel
                repeat(count) {
                    val x = samples[i].toDouble()
                    val y = filter.b0 * x + z1
                    z1 = filter.b1 * x - filter.a1 * y + z2
                    z2 = filter.b2 * x - filter.a2 * y
                    samples[i] = y.toFloat()
                    i += channels
                }
                // Values this small only slow the processor down.
                memory[at] = if (abs(z1) < 1e-15) 0.0 else z1
                memory[at + 1] = if (abs(z2) < 1e-15) 0.0 else z2
            }
        }
        for (frame in from until from + count) {
            val start = frame * channels
            if (width > 0f) {
                // Only what differs between the ears is raised: the middle, and mono, stay the same.
                val middle = (samples[start] + samples[start + 1]) / 2
                val side = (samples[start] - samples[start + 1]) / 2 * (1 + width)
                samples[start] = middle + side
                samples[start + 1] = middle - side
            }
            var peak = 0f
            for (i in start until start + channels) {
                samples[i] *= preamp
                peak = maxOf(peak, abs(samples[i]))
            }
            limit += (1 - limit) * release
            if (peak * limit > CEILING) limit = CEILING / peak
            for (i in start until start + channels) samples[i] *= limit
        }
    }

    private companion object {
        /** Frames between two steps of a change; about 3 ms. */
        const val BLOCK = 128
        val FILTERS = EqualizerSettings.BANDS_HZ.size + 1
        const val GLIDE = 0.2f
        const val MAX_WIDTH = 1.2f
        const val CEILING = 0.985f
        const val HEADROOM = 0.5
        const val LIMITER_RELEASE_S = 0.15
        val PROBES_HZ = generateSequence(20.0) { it * 1.26 }.takeWhile { it < 18_000 }.toList()
    }
}

private val EqualizerSettings.isNeutral: Boolean get() = !enabled || (bassBoost == 0 && surround == 0 && gains.all { it == 0f })

private fun Int.toBassDb() = this / 100f * MAX_BASS_DB

/** One octave wide. */
private const val BAND_Q = 1.41
private const val BASS_HZ = 90.0
private const val MAX_BASS_DB = 10f
private const val CURVE_RATE = 48_000
