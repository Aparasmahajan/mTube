package com.utube.core.testing

import com.utube.core.extractor.model.ChannelRef
import com.utube.core.extractor.model.ChannelSummary
import com.utube.core.extractor.model.ResolvedVideo
import com.utube.core.extractor.model.StreamSet
import com.utube.core.extractor.model.TextFormat
import com.utube.core.extractor.model.VideoDetails
import com.utube.core.extractor.model.VideoSummary

fun testVideoSummary(id: String, title: String = "Video $id") = VideoSummary(
    id = id, title = title, channelName = "Channel", channelId = "UC" + "x".repeat(22),
    thumbnails = emptyList(), durationSeconds = 125, viewCount = 1_234, uploadedText = "1 day ago",
    isShort = false, isLive = false, isChannelVerified = false,
)

fun testChannelSummary(id: String = "UC" + "y".repeat(22)) = ChannelSummary(
    id = id, name = "Channel $id", thumbnails = emptyList(), subscriberCount = 10, videoCount = 3,
    description = null, isVerified = false,
)

fun testVideoDetails(id: String, related: List<VideoSummary> = emptyList()) = VideoDetails(
    id = id, title = "Video $id", description = "", descriptionFormat = TextFormat.PLAIN,
    channel = ChannelRef("UC" + "x".repeat(22), "Channel", emptyList(), 100, false),
    thumbnails = emptyList(), durationSeconds = 125, viewCount = 1_234, likeCount = 12,
    uploadDate = null, uploadedText = "1 day ago", isLive = false, isShort = false, ageLimit = 0,
    category = null, tags = emptyList(), chapters = emptyList(), related = related,
)

fun testResolvedVideo(id: String, related: List<VideoSummary> = emptyList()) = ResolvedVideo(
    details = testVideoDetails(id, related),
    streams = StreamSet(emptyList(), emptyList(), emptyList(), null, "https://example.com/$id.m3u8", emptyList()),
    source = "test",
)
