package com.utube.core.data.repository

import com.utube.core.integrations.ReturnDislikeClient
import com.utube.core.integrations.SkipSegment
import com.utube.core.integrations.SponsorBlockClient
import com.utube.core.integrations.VoteCounts
import javax.inject.Inject
import kotlinx.coroutines.flow.first

/** Third-party extras for the watch page, each switched off by its setting. */
interface IntegrationsRepository {
    /** SponsorBlock segments in the enabled categories; empty when SponsorBlock is off. */
    suspend fun skipSegments(videoId: String): List<SkipSegment>

    /** Return YouTube Dislike votes; null when the integration is off or has no data. */
    suspend fun votes(videoId: String): VoteCounts?
}

internal class DefaultIntegrationsRepository @Inject constructor(
    private val preferences: UserPreferencesRepository,
    private val sponsorBlock: SponsorBlockClient,
    private val returnDislike: ReturnDislikeClient,
) : IntegrationsRepository {

    override suspend fun skipSegments(videoId: String): List<SkipSegment> {
        val prefs = preferences.preferences.first()
        if (!prefs.sponsorBlock) return emptyList()
        return sponsorBlock.segments(videoId, prefs.sponsorBlockCategories.mapTo(mutableSetOf()) { it.apiName })
    }

    override suspend fun votes(videoId: String): VoteCounts? {
        if (!preferences.preferences.first().returnDislike) return null
        return returnDislike.votes(videoId)
    }
}
