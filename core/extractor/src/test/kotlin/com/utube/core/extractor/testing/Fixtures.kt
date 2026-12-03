package com.utube.core.extractor.testing

import com.utube.core.extractor.model.ChannelRef
import com.utube.core.extractor.model.ResolvedVideo
import com.utube.core.extractor.model.StreamSet
import com.utube.core.extractor.model.TextFormat
import com.utube.core.extractor.model.VideoDetails

fun details(id: String) = VideoDetails(
    id = id, title = "title", description = "", descriptionFormat = TextFormat.PLAIN,
    channel = ChannelRef(null, "channel", emptyList(), null, false),
    thumbnails = emptyList(), durationSeconds = 60, viewCount = null, likeCount = null,
    uploadDate = null, uploadedText = null, isLive = false, isShort = false, ageLimit = 0,
    category = null, tags = emptyList(), chapters = emptyList(), related = emptyList(),
)

private val EMPTY_STREAMS = StreamSet(emptyList(), emptyList(), emptyList(), null, null, emptyList())

fun playableVideo(id: String) = ResolvedVideo(
    details = details(id),
    streams = EMPTY_STREAMS.copy(hlsManifestUrl = "https://example.com/master.m3u8"),
    source = "fixture",
)

fun unplayableVideo(id: String) = ResolvedVideo(details(id), EMPTY_STREAMS, source = "fixture")
