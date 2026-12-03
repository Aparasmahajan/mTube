package com.utube.core.testing

import com.utube.core.data.repository.IntegrationsRepository
import com.utube.core.integrations.SkipSegment
import com.utube.core.integrations.VoteCounts

class FakeIntegrationsRepository : IntegrationsRepository {
    val segments = mutableMapOf<String, List<SkipSegment>>()
    val votes = mutableMapOf<String, VoteCounts>()

    override suspend fun skipSegments(videoId: String): List<SkipSegment> = segments[videoId].orEmpty()

    override suspend fun votes(videoId: String): VoteCounts? = votes[videoId]
}
