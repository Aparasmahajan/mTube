package com.utube.core.testing

import com.utube.core.data.repository.CommentsRepository
import com.utube.core.data.repository.FeedMemory
import com.utube.core.data.repository.FeedMemoryRepository
import com.utube.core.data.repository.HiddenItems
import com.utube.core.data.repository.ShortsRepository
import com.utube.core.extractor.model.CommentPage
import com.utube.core.extractor.model.PageToken
import com.utube.core.extractor.model.VideoLink
import com.utube.core.extractor.model.VideoSummary
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

class FakeFeedMemoryRepository : FeedMemoryRepository {
    override val hidden = MutableStateFlow(HiddenItems())
    val shown = linkedMapOf<String, Instant>()

    override suspend fun markShown(videoIds: Collection<String>) = videoIds.forEach { shown[it] = Instant.EPOCH.plusSeconds(shown.size.toLong()) }

    override suspend fun snapshot() = FeedMemory(shown.toMap(), hidden.value)

    override suspend fun hideVideo(videoId: String) = hidden.update { it.copy(videos = it.videos + videoId) }

    override suspend fun hideChannel(channelId: String) = hidden.update { it.copy(channels = it.channels + channelId) }

    override suspend fun reset() {
        shown.clear()
        hidden.value = HiddenItems()
    }
}

/** Answers from queues: each entry may be a list or a [Throwable] to throw. */
class FakeShortsRepository : ShortsRepository {
    val answers = ArrayDeque<Any>()
    val moreAnswers = ArrayDeque<Any>()

    override suspend fun feed(refresh: Boolean) = answer(answers.removeFirstOrNull())

    override suspend fun more(listed: List<String>) = answer(moreAnswers.removeFirstOrNull())

    val fullVideos = mutableMapOf<String, VideoLink>()

    override suspend fun fullVideoOf(shortId: String): VideoLink? = fullVideos[shortId]

    @Suppress("UNCHECKED_CAST")
    private fun answer(value: Any?): List<VideoSummary> = when (value) {
        is Throwable -> throw value
        is List<*> -> value as List<VideoSummary>
        else -> emptyList()
    }
}

class FakeCommentsRepository : CommentsRepository {
    val pages = mutableMapOf<String, CommentPage>()
    val morePages = ArrayDeque<CommentPage>()

    override suspend fun comments(videoId: String) = pages[videoId] ?: CommentPage(emptyList(), null)

    override suspend fun more(page: PageToken) = morePages.removeFirstOrNull() ?: CommentPage(emptyList(), null)
}
