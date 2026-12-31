package com.utube.core.data.model

/**
 * The music equalizer: ten bands an octave apart, a bass boost and a wider stereo image. It's the app's
 * own, so it's the same on every phone.
 */
data class EqualizerSettings(
    val enabled: Boolean = false,
    /** Decibels, one per band of [BANDS_HZ]. */
    val gains: List<Float> = FLAT,
    /** The preset [gains] came from: a built-in one's name, or one of [saved]. Null once changed by hand. */
    val preset: String? = null,
    /** 0 to 100. */
    val bassBoost: Int = 0,
    /** 0 to 100. */
    val surround: Int = 0,
    /** Presets the listener made. */
    val saved: List<SavedPreset> = emptyList(),
) {
    data class SavedPreset(val name: String, val gains: List<Float>)

    companion object {
        val BANDS_HZ = listOf(31, 62, 125, 250, 500, 1_000, 2_000, 4_000, 8_000, 16_000)
        const val MAX_GAIN_DB = 12f
        val FLAT = List(BANDS_HZ.size) { 0f }

        /** [gains] made to fit: one per band, none beyond what's allowed. */
        fun fit(gains: List<Float>): List<Float> =
            List(BANDS_HZ.size) { (gains.getOrNull(it) ?: 0f).coerceIn(-MAX_GAIN_DB, MAX_GAIN_DB) }

        /**
         * Levels set on the phone's own equalizer, which the app used before: nearly always these five
         * bands, in millibels. Each new band takes the level the old curve had there.
         */
        fun fromDeviceLevels(levels: List<Int>): List<Float>? {
            if (levels.size != DEVICE_BANDS_HZ.size) return null
            return fit(
                BANDS_HZ.map { hz ->
                    val above = DEVICE_BANDS_HZ.indexOfFirst { it >= hz }
                    val level = when (above) {
                        0 -> levels.first().toFloat()
                        -1 -> levels.last().toFloat()
                        else -> {
                            val from = kotlin.math.ln(DEVICE_BANDS_HZ[above - 1].toFloat())
                            val to = kotlin.math.ln(DEVICE_BANDS_HZ[above].toFloat())
                            val part = (kotlin.math.ln(hz.toFloat()) - from) / (to - from)
                            levels[above - 1] + part * (levels[above] - levels[above - 1])
                        }
                    }
                    level / 100f
                },
            )
        }

        private val DEVICE_BANDS_HZ = listOf(60, 230, 910, 3_600, 14_000)
    }
}
