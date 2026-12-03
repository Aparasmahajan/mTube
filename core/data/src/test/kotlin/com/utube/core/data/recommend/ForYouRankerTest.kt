package com.utube.core.data.recommend

import com.utube.core.data.model.HistoryEntry
import com.utube.core.data.model.SavedVideo
import com.utube.core.testing.testVideoSummary
import java.time.Duration
import java.time.Instant
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ForYouRankerTest {

    private val now = Instant.parse("2026-12-03T12:00:00Z")

    private fun watched(id: String, daysAgo: Long, channel: String = "UC_$id", positionMs: Long = 0, duration: Long? = null) =
        HistoryEntry(SavedVideo(id, "Video $id", "Channel $channel", channel, null, duration), now.minus(Duration.ofDays(daysAgo)), positionMs)

    private fun video(id: String, channel: String) = testVideoSummary(id).copy(channelId = channel, channelName = channel)

    @Test
    fun seedWeight_halvesEvery21DaysAndRewardsWatchingToTheEnd() {
        val fresh = ForYouRanker.seedWeight(watched("a", 0), now)
        val old = ForYouRanker.seedWeight(watched("a", 21), now)
        val finished = ForYouRanker.seedWeight(watched("a", 0, positionMs = 100_000, duration = 100), now)
        val abandoned = ForYouRanker.seedWeight(watched("a", 0, positionMs = 1_000, duration = 100), now)

        assertEquals(fresh / 2, old, 1e-6)
        assertEquals(1.5, finished, 1e-6)
        assertEquals(0.51, abandoned, 1e-6)
        assertEquals("unknown progress counts as half watched", 1.0, fresh, 1e-6)
    }

    @Test
    fun pickSeeds_takesDistinctEntriesUpToTheCount() {
        val history = (1..30).map { watched("v$it", it.toLong()) } + watched("v1", 40)

        val seeds = ForYouRanker.pickSeeds(history, now, Random(7))

        assertEquals(ForYouRanker.SEEDS_PER_REFRESH, seeds.size)
        assertEquals(seeds.size, seeds.map { it.first.video.videoId }.toSet().size)
        // Only the strongest SEED_POOL entries are eligible.
        assertTrue(seeds.all { it.first.video.videoId.removePrefix("v").toInt() <= ForYouRanker.SEED_POOL })
    }

    @Test
    fun pickSeeds_differsBetweenRefreshes() {
        val history = (1..20).map { watched("v$it", 0) }

        val picks = (1..5).map { seed -> ForYouRanker.pickSeeds(history, now, Random(seed)).map { it.first.video.videoId }.toSet() }

        assertTrue(picks.toSet().size > 1)
    }

    @Test
    fun channelAffinity_isRelativeToTheMostWatchedChannel() {
        val history = listOf(watched("a", 0, "UC1"), watched("b", 0, "UC1"), watched("c", 0, "UC2"))

        assertEquals(mapOf("UC1" to 1.0, "UC2" to 0.5), ForYouRanker.channelAffinity(history, now))
    }

    @Test
    fun fromMix_skipsTheSeedAndDecaysByPosition() {
        val mix = listOf(video("seed", "A"), video("x", "B"), video("y", "C"))

        val candidates = ForYouRanker.fromMix("seed", 1.0, mix)

        assertEquals(listOf("x", "y"), candidates.map { it.video.id })
        assertTrue(candidates[0].score > candidates[1].score)
    }

    @Test
    fun rank_sumsVotesDropsWatchedAndSpreadsChannels() {
        val candidates = listOf(
            // "shared" is in two mixes, so it beats any single vote.
            Candidate(video("shared", "S"), 0.6, CandidateSource.MIX),
            Candidate(video("shared", "S"), 0.6, CandidateSource.MIX),
            Candidate(video("a1", "A"), 1.0, CandidateSource.MIX),
            Candidate(video("a2", "A"), 0.95, CandidateSource.MIX),
            Candidate(video("a3", "A"), 0.9, CandidateSource.MIX),
            Candidate(video("b1", "B"), 0.7, CandidateSource.SUBSCRIPTION),
            Candidate(video("seen", "B"), 5.0, CandidateSource.MIX),
        )

        val ranked = ForYouRanker.rank(candidates, watched = setOf("seen"), affinity = emptyMap()).map { it.id }

        assertEquals("shared", ranked.first())
        assertTrue("seen" !in ranked)
        // A second video from channel A is damped (0.95 * 0.6) below b1's 0.7.
        assertEquals(listOf("shared", "a1", "b1", "a2", "a3"), ranked)
    }

    @Test
    fun rank_prefersTheCopyWithDurationAndAddsChannelAffinity() {
        val bare = video("v", "A").copy(durationSeconds = null, viewCount = null)
        val rich = video("v", "A")
        val other = video("w", "B")

        val ranked = ForYouRanker.rank(
            listOf(Candidate(bare, 0.5, CandidateSource.SUBSCRIPTION), Candidate(rich, 0.1, CandidateSource.MIX), Candidate(other, 0.65, CandidateSource.MIX)),
            watched = emptySet(),
            affinity = mapOf("A" to 1.0),
        )

        assertEquals(listOf("v", "w"), ranked.map { it.id })
        assertEquals(125L, ranked.first().durationSeconds)
    }

    @Test
    fun fromSubscriptions_favoursFreshUploads() {
        val fresh = video("new", "A").copy(uploadDate = now.minus(Duration.ofHours(1)))
        val stale = video("old", "A").copy(uploadDate = now.minus(Duration.ofDays(14)))

        val (a, b) = ForYouRanker.fromSubscriptions(listOf(fresh, stale), now)

        assertTrue(a.score > b.score * 3.9)
    }
}
