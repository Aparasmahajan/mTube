package com.utube.core.data.model

import kotlin.math.abs
import kotlin.math.roundToInt

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/**
 * Music streaming quality. YouTube serves lossy audio only: about 160 kbps Opus at best (256 kbps
 * for some Premium sessions), 128 kbps AAC, and 50–70 kbps for low data use.
 */
enum class AudioQuality {
    /** The highest bitrate offered. */
    MAX,

    /** About 128 kbps. */
    NORMAL,

    /** The smallest stream, to save data. */
    LOW,
}

/** When Home plays the video it rests on, without sound. */
enum class FeedPreviews { ALWAYS, WIFI, OFF }

data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** Pure-black backgrounds in dark mode. */
    val amoled: Boolean = false,
    /** Material You wallpaper colors (Android 12+) instead of the neutral default palette. */
    val dynamicColor: Boolean = false,
    /** Keep playing after the app goes to the background or the screen turns off. */
    val backgroundPlay: Boolean = true,
    /** Shrink a playing video into a floating window when leaving the app. */
    val pictureInPicture: Boolean = true,
    /** Skip SponsorBlock segments in [sponsorBlockCategories]. */
    val sponsorBlock: Boolean = true,
    val sponsorBlockCategories: Set<SponsorCategory> = SponsorCategory.DEFAULTS,
    /** Show Return YouTube Dislike estimates next to the like count. */
    val returnDislike: Boolean = true,
    /** Stop adding to watch history (and saving resume positions). */
    val historyPaused: Boolean = false,
    /** Video playback speed: the default from Settings, or the last one picked. */
    val playbackSpeed: Float = 1f,
    /** The speeds the player offers, as in YouTube Vanced: from, to, and the step between. */
    val speedRange: SpeedRange = SpeedRange(),
    /** The speed while pressing and holding the video, as on YouTube. */
    val holdSpeed: Float = 2f,
    /** Speed of Shorts, apart from other videos: the default from Settings, or the last one picked. */
    val shortsSpeed: Float = 1f,
    /** How far a double-tap (and the ± buttons) seeks the video, in seconds. */
    val seekStepSeconds: Int = 10,
    /** When a video ends, play the next one after a short countdown, as on YouTube. */
    val autoplayNext: Boolean = true,
    /** Muted playback in Home. Not on mobile data unless asked for, since it adds up. */
    val feedPreviews: FeedPreviews = FeedPreviews.WIFI,
    /** In the dark theme, light up the page around the video in its colors. */
    val ambientMode: Boolean = true,
    /** In fullscreen, keep a thin line showing how far the video is while the controls are hidden. */
    val fullscreenProgressLine: Boolean = false,
    /** Music quality on unmetered networks (Wi-Fi). */
    val audioQualityWifi: AudioQuality = AudioQuality.MAX,
    /** Music quality on metered networks (mobile data). */
    val audioQualityMobile: AudioQuality = AudioQuality.NORMAL,
    /** Quality of songs saved for offline listening. */
    val downloadQuality: AudioQuality = AudioQuality.MAX,
    /** Turn loud songs down to YouTube's reference level, as YouTube Music does. */
    val normalizeVolume: Boolean = true,
    /**
     * When YouTube extraction fails, try a public Piped server. Off by default: the server then
     * sees which video is being opened and serves its streams.
     */
    val pipedFallback: Boolean = false,
    /** The music equalizer, as last set. */
    val equalizer: EqualizerSettings = EqualizerSettings(),
    /** Seconds over which one song fades into the next; 0 plays them back to back. */
    val crossfadeSeconds: Int = 0,
    /** Skip over silent stretches in songs and podcasts. */
    val skipSilence: Boolean = false,
    /** Play and save songs from free catalogues when they have them lossless or at 320 kbps. */
    val otherSources: Boolean = false,
    /** The listener's own key for Jamendo; without one it isn't asked. */
    val jamendoClientId: String = "",
    /** Music queues play shuffled, as last left. */
    val musicShuffle: Boolean = false,
    /** Songs saved for offline listening wait for Wi-Fi. */
    val downloadOnWifiOnly: Boolean = false,
    /** The music library shows playlists alone, without liked songs, history and the like; in the car, too. */
    val playlistsOnly: Boolean = false,
)

/** The longest crossfade offered, as in YouTube Music. */
const val MAX_CROSSFADE_SECONDS = 12

/** The speeds offered: [min] to [max] in steps of [step]. */
data class SpeedRange(val min: Float = 0.25f, val max: Float = 2.5f, val step: Float = 0.25f) {
    /** Every speed offered, e.g. 0.25×, 0.5× … 2.5×; always includes 1×. */
    val values: List<Float>
        get() {
            val count = ((max - min) / step + 0.001f).toInt()
            val steps = (0..count).map { (((min + it * step) * 100).roundToInt() / 100f) }
            return (steps + 1f).filter { it in min..max }.distinct().sorted()
        }

    /** [speed] moved to the nearest value offered. */
    fun snap(speed: Float): Float = values.minByOrNull { abs(it - speed) } ?: 1f

    /** The speeds offered for Shorts, which always play with sound. */
    val forShorts: SpeedRange get() = copy(max = max.coerceAtMost(MAX_WITH_SOUND))

    companion object {
        /** The player can't speed up sound beyond this. */
        private const val MAX_WITH_SOUND = 8f

        /** Choices in Settings. */
        val MIN_CHOICES = listOf(0.25f, 0.5f, 0.75f, 1f)
        val MAX_CHOICES = listOf(1.5f, 2f, 2.5f, 3f, 4f, 5f, 8f, 10f)
        val STEP_CHOICES = listOf(0.05f, 0.1f, 0.25f, 0.5f)
        val HOLD_CHOICES = listOf(1.5f, 2f, 2.5f, 3f, 4f)
    }
}

/** The double-tap seek steps offered in Settings, as on YouTube. */
val SEEK_STEPS_SECONDS = listOf(5, 10, 15, 30)
