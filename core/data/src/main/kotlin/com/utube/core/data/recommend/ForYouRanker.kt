package com.utube.core.data.recommend

import com.utube.core.data.model.HistoryEntry
import com.utube.core.extractor.model.VideoSummary
import java.time.Duration
import java.time.Instant
import kotlin.math.exp
import kotlin.math.pow
import kotlin.random.Random

/** Where a candidate came from; kept for tuning and for the paper's measurements. */
internal enum class CandidateSource { MIX, SUBSCRIPTION, CHANNEL }

/** A video that might be recommended, with how strongly one source vouches for it. */
internal data class Candidate(val video: VideoSummary, val score: Double, val source: CandidateSource)

/**
 * The local "For you" ranking, built only from what's on the device:
 *
 * 1. **Seeds**: recently watched videos, weighted by recency (halving every 21 days) and how
 *    much of them was watched. A few are sampled per refresh, so pulling to refresh shows new picks.
 * 2. **Candidates**: each seed's YouTube mix (related videos, nearer the top counts more),
 *    recent uploads from subscriptions, and recent uploads from channels watched often.
 * 3. **Score**: the sum of every source's vote, plus a bonus for channels the user watches.
 *    Watched videos are dropped.
 * 4. **Diversity**: a greedy re-rank damps each further pick from the same channel.
 *
 * Pure functions with an injected clock and random source, so they're unit-tested directly.
 */
internal object ForYouRanker {

    const val SEED_POOL = 20
    const val SEEDS_PER_REFRESH = 6
    const val AFFINITY_CHANNELS = 3
    const val RESULT_LIMIT = 60

    private const val SEED_HALF_LIFE_DAYS = 21.0
    private const val UPLOAD_HALF_LIFE_DAYS = 7.0
    private const val MIX_POSITION_DECAY = 0.1
    private const val SUBSCRIPTION_WEIGHT = 0.6
    private const val CHANNEL_WEIGHT = 0.5
    private const val AFFINITY_BONUS = 0.3
    private const val SAME_CHANNEL_DAMPING = 0.6

    /** How much each history entry says about current taste. */
    fun seedWeight(entry: HistoryEntry, now: Instant): Double {
        val recency = decay(entry.watchedAt, now, SEED_HALF_LIFE_DAYS)
        val duration = entry.video.durationSeconds
        // Imported history has no position; count it as half watched.
        val completion = if (duration != null && duration > 0) (entry.positionMs / (duration * 1000.0)).coerceIn(0.0, 1.0) else 0.5
        return recency * (0.5 + completion)
    }

    /** Picks seeds from the strongest [SEED_POOL] entries, weighted, without repeats. */
    fun pickSeeds(history: List<HistoryEntry>, now: Instant, random: Random, count: Int = SEEDS_PER_REFRESH): List<Pair<HistoryEntry, Double>> {
        val pool = history.distinctBy { it.video.videoId }
            .map { it to seedWeight(it, now) }
            .sortedByDescending { it.second }
            .take(SEED_POOL)
            .toMutableList()
        val picked = mutableListOf<Pair<HistoryEntry, Double>>()
        while (picked.size < count && pool.isNotEmpty()) {
            val total = pool.sumOf { it.second }
            var target = random.nextDouble() * total
            val index = pool.indexOfFirst { (_, weight) -> target -= weight; target <= 0 }.takeIf { it >= 0 } ?: pool.lastIndex
            picked += pool.removeAt(index)
        }
        return picked
    }

    /** Per channel, how much of the recent watching went to it; the top channel is 1. */
    fun channelAffinity(history: List<HistoryEntry>, now: Instant): Map<String, Double> {
        val sums = history.mapNotNull { entry -> entry.video.channelId?.let { it to seedWeight(entry, now) } }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, weights) -> weights.sum() }
        val top = sums.values.maxOrNull() ?: return emptyMap()
        return sums.mapValues { it.value / top }
    }

    /** A seed's mix as candidates: the seed itself (first) is skipped, earlier positions count more. */
    fun fromMix(seedId: String, seedWeight: Double, mix: List<VideoSummary>): List<Candidate> =
        mix.filter { it.id != seedId }.mapIndexed { index, video ->
            Candidate(video, seedWeight / (1 + MIX_POSITION_DECAY * index), CandidateSource.MIX)
        }

    fun fromSubscriptions(uploads: List<VideoSummary>, now: Instant): List<Candidate> =
        uploads.map { Candidate(it, SUBSCRIPTION_WEIGHT * uploadFreshness(it, now), CandidateSource.SUBSCRIPTION) }

    fun fromChannel(affinity: Double, uploads: List<VideoSummary>, now: Instant): List<Candidate> =
        uploads.map { Candidate(it, CHANNEL_WEIGHT * affinity * uploadFreshness(it, now), CandidateSource.CHANNEL) }

    fun rank(
        candidates: List<Candidate>,
        watched: Set<String>,
        affinity: Map<String, Double>,
        limit: Int = RESULT_LIMIT,
    ): List<VideoSummary> {
        val scored = candidates
            .filter { it.video.id !in watched }
            .groupBy { it.video.id }
            .map { (_, votes) ->
                // Keep the richest copy of the video (mix items have durations, RSS items don't).
                val video = votes.map { it.video }.maxBy { (if (it.durationSeconds != null) 2 else 0) + (if (it.viewCount != null) 1 else 0) }
                val bonus = AFFINITY_BONUS * (video.channelId?.let(affinity::get) ?: 0.0)
                video to votes.sumOf { it.score } + bonus
            }
            .toMutableList()

        val result = mutableListOf<VideoSummary>()
        val perChannel = mutableMapOf<String, Int>()
        while (result.size < limit && scored.isNotEmpty()) {
            val best = scored.indices.maxBy { i ->
                val (video, score) = scored[i]
                score * SAME_CHANNEL_DAMPING.pow(perChannel[video.channelKey()] ?: 0)
            }
            val (video, _) = scored.removeAt(best)
            result += video
            perChannel[video.channelKey()] = (perChannel[video.channelKey()] ?: 0) + 1
        }
        return result
    }

    private fun VideoSummary.channelKey() = channelId ?: channelName ?: id

    /** Undated uploads count as a week old. */
    private fun uploadFreshness(video: VideoSummary, now: Instant): Double =
        decay(video.uploadDate ?: now.minus(Duration.ofDays(7)), now, UPLOAD_HALF_LIFE_DAYS)

    private fun decay(at: Instant, now: Instant, halfLifeDays: Double): Double {
        val days = Duration.between(at, now).toMinutes().coerceAtLeast(0) / (60.0 * 24)
        return exp(-days * LN2 / halfLifeDays)
    }

    private const val LN2 = 0.6931471805599453
}
