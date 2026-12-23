package com.utube.core.extractor.model

/** One comment or reply, as shown under a video. */
data class Comment(
    val id: String,
    val author: String,
    val authorChannelId: String?,
    val authorAvatars: List<Thumbnail>,
    val text: String,
    val textFormat: TextFormat,
    val likeCount: Long?,
    /** Relative text as shown by YouTube, e.g. "3 days ago". */
    val publishedText: String?,
    val isPinned: Boolean,
    /** The creator gave it a heart. */
    val isHearted: Boolean,
    /** Written by the video's own channel. */
    val isCreator: Boolean,
    val isVerified: Boolean,
    val replyCount: Int,
    /** Pass to `commentsMore` for the replies; null when there are none. */
    val replies: PageToken?,
)

data class CommentPage(
    val items: List<Comment>,
    val nextPage: PageToken?,
    /** All comments on the video, where YouTube says. */
    val totalCount: Long? = null,
    val isDisabled: Boolean = false,
)
