package com.utube.core.data.repository

import com.utube.core.extractor.VideoExtractor
import com.utube.core.extractor.model.Comment
import com.utube.core.extractor.model.CommentPage
import com.utube.core.extractor.model.PageToken
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Public comments, read-only. */
interface CommentsRepository {
    suspend fun comments(videoId: String): CommentPage

    /** The next page, or a comment's replies. */
    suspend fun more(page: PageToken): CommentPage
}

internal class DefaultCommentsRepository @Inject constructor(
    private val extractor: VideoExtractor,
) : CommentsRepository {
    override suspend fun comments(videoId: String) = extractor.comments(videoId)
    override suspend fun more(page: PageToken) = extractor.commentsMore(page)
}

data class CommentsState(
    val videoId: String? = null,
    val comments: List<Comment> = emptyList(),
    val totalCount: Long? = null,
    val isDisabled: Boolean = false,
    val isLoading: Boolean = false,
    val error: Throwable? = null,
    val nextPage: PageToken? = null,
    /** Replies that were opened, by comment id. */
    val replies: Map<String, Replies> = emptyMap(),
) {
    data class Replies(
        val items: List<Comment> = emptyList(),
        val nextPage: PageToken? = null,
        val isLoading: Boolean = false,
    )
}

/** The comments of one video at a time, for a view model: pages, replies and errors. */
class CommentsLoader(private val scope: CoroutineScope, private val repository: CommentsRepository) {

    private val _state = MutableStateFlow(CommentsState())
    val state: StateFlow<CommentsState> = _state.asStateFlow()

    private var job: Job? = null

    /** Loads [videoId]'s comments unless they're already here (or on their way). */
    fun open(videoId: String) {
        val current = _state.value
        if (current.videoId == videoId && current.error == null) return
        job?.cancel()
        _state.value = CommentsState(videoId, isLoading = true)
        job = fetch(videoId) { repository.comments(videoId) }
    }

    fun loadMore() {
        val current = _state.value
        val videoId = current.videoId ?: return
        val token = current.nextPage ?: return
        if (current.isLoading) return
        _state.update { it.copy(isLoading = true, error = null) }
        job = fetch(videoId) { repository.more(token) }
    }

    /** Opens a comment's replies, or loads more of them. */
    fun loadReplies(comment: Comment) {
        val videoId = _state.value.videoId ?: return
        val current = _state.value.replies[comment.id]
        if (current?.isLoading == true) return
        val token = (if (current == null) comment.replies else current.nextPage) ?: return
        setReplies(videoId, comment.id, (current ?: CommentsState.Replies()).copy(isLoading = true))
        scope.launch {
            val before = current?.items.orEmpty()
            val next = try {
                val page = repository.more(token)
                CommentsState.Replies((before + page.items).distinctBy(Comment::id), page.nextPage)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                current // back to how it was; tapping again retries
            }
            setReplies(videoId, comment.id, next)
        }
    }

    private fun fetch(videoId: String, block: suspend () -> CommentPage): Job = scope.launch {
        try {
            val page = block()
            updateFor(videoId) {
                it.copy(
                    comments = (it.comments + page.items).distinctBy(Comment::id),
                    nextPage = page.nextPage,
                    totalCount = page.totalCount ?: it.totalCount,
                    isDisabled = page.isDisabled,
                    isLoading = false,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            updateFor(videoId) { it.copy(isLoading = false, error = e) }
        }
    }

    private fun setReplies(videoId: String, commentId: String, replies: CommentsState.Replies?) = updateFor(videoId) {
        it.copy(replies = if (replies == null) it.replies - commentId else it.replies + (commentId to replies))
    }

    private fun updateFor(videoId: String, transform: (CommentsState) -> CommentsState) =
        _state.update { if (it.videoId == videoId) transform(it) else it }
}
