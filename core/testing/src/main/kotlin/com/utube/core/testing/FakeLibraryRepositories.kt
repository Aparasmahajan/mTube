package com.utube.core.testing

import com.utube.core.data.io.ImportedWatch
import com.utube.core.data.model.HistoryEntry
import com.utube.core.data.model.Playlist
import com.utube.core.data.model.PlaylistItem
import com.utube.core.data.model.SavedVideo
import com.utube.core.data.model.Subscription
import com.utube.core.data.repository.ChannelRepository
import com.utube.core.data.repository.ChannelToFollow
import com.utube.core.data.repository.FeedRefreshResult
import com.utube.core.data.repository.HistoryRepository
import com.utube.core.data.repository.PlaylistRepository
import com.utube.core.data.repository.SubscriptionRepository
import com.utube.core.extractor.model.ChannelDetails
import com.utube.core.extractor.model.ChannelPage
import com.utube.core.extractor.model.PageToken
import com.utube.core.extractor.model.PlaylistPage
import com.utube.core.extractor.model.VideoPage
import com.utube.core.extractor.model.VideoSummary
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

class FakeSubscriptionRepository : SubscriptionRepository {
    override val subscriptions = MutableStateFlow<List<Subscription>>(emptyList())
    override val feed = MutableStateFlow<List<VideoSummary>>(emptyList())
    var refreshes = 0
    var refreshError: Throwable? = null

    override fun isSubscribed(channelId: String): Flow<Boolean> =
        subscriptions.map { list -> list.any { it.channelId == channelId } }

    override suspend fun subscribe(channel: ChannelToFollow) = subscriptions.update { list ->
        list.filterNot { it.channelId == channel.channelId } + Subscription(channel.channelId, channel.name, channel.avatarUrl, Instant.EPOCH)
    }

    override suspend fun unsubscribe(channelId: String) = subscriptions.update { list -> list.filterNot { it.channelId == channelId } }

    override suspend fun import(channels: List<ChannelToFollow>): Int {
        val before = subscriptions.value.size
        channels.forEach { subscribe(it) }
        return subscriptions.value.size - before
    }

    override suspend fun refreshFeed(): FeedRefreshResult {
        refreshes++
        refreshError?.let { throw it }
        return FeedRefreshResult(subscriptions.value.size, 0)
    }
}

class FakeHistoryRepository : HistoryRepository {
    val entries = MutableStateFlow<List<HistoryEntry>>(emptyList())
    override val progress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val positions = mutableMapOf<String, Long>()
    val recorded = mutableListOf<SavedVideo>()
    var resumeAt = mutableMapOf<String, Long>()

    override fun history(limit: Int): Flow<List<HistoryEntry>> = entries

    override suspend fun record(video: SavedVideo) {
        recorded += video
        entries.update { list -> listOf(HistoryEntry(video, Instant.EPOCH, 0)) + list.filterNot { it.video.videoId == video.videoId } }
    }

    override suspend fun savePosition(videoId: String, positionMs: Long) {
        positions[videoId] = positionMs
    }

    override suspend fun resumePosition(videoId: String): Long = resumeAt[videoId] ?: 0

    override suspend fun remove(videoId: String) = entries.update { list -> list.filterNot { it.video.videoId == videoId } }

    override suspend fun clear() = entries.update { emptyList() }

    val imported = mutableListOf<ImportedWatch>()

    override suspend fun import(watches: List<ImportedWatch>): Int {
        val known = entries.value.mapTo(mutableSetOf()) { it.video.videoId }
        val added = watches.filter { it.videoId !in known }
        imported += added
        entries.update { list ->
            list + added.map { HistoryEntry(SavedVideo(it.videoId, it.title, it.channelName, it.channelId, null, null), it.watchedAt, 0) }
        }
        return added.size
    }
}

class FakePlaylistRepository : PlaylistRepository {
    private var nextId = 2L
    val names = MutableStateFlow(mapOf(Playlist.WATCH_LATER_ID to "Watch later", Playlist.LIKED_ID to "Liked videos"))
    val contents = MutableStateFlow<Map<Long, List<SavedVideo>>>(emptyMap())

    override val playlists: Flow<List<Playlist>> = names.map { all ->
        all.map { (id, name) ->
            val items = contents.value[id].orEmpty()
            Playlist(id, name, items.size, items.firstOrNull()?.thumbnailUrl, Instant.EPOCH)
        }
    }

    override fun playlist(id: Long): Flow<Playlist?> = playlists.map { list -> list.firstOrNull { it.id == id } }

    override fun items(playlistId: Long): Flow<List<PlaylistItem>> =
        contents.map { all -> all[playlistId].orEmpty().mapIndexed { index, video -> PlaylistItem(playlistId, video, index) } }

    override fun playlistsContaining(videoId: String): Flow<Set<Long>> =
        contents.map { all -> all.filterValues { list -> list.any { it.videoId == videoId } }.keys }

    override suspend fun create(name: String): Long {
        val id = nextId++
        names.update { it + (id to name) }
        return id
    }

    override suspend fun rename(id: Long, name: String) = names.update { it + (id to name) }

    override suspend fun delete(id: Long) {
        if (id != Playlist.WATCH_LATER_ID && id != Playlist.LIKED_ID) names.update { it - id }
    }

    override suspend fun add(playlistId: Long, video: SavedVideo) = contents.update { all ->
        all + (playlistId to (all[playlistId].orEmpty().filterNot { it.videoId == video.videoId } + video))
    }

    override suspend fun remove(playlistId: Long, videoId: String) = contents.update { all ->
        all + (playlistId to all[playlistId].orEmpty().filterNot { it.videoId == videoId })
    }
}

class FakeChannelRepository : ChannelRepository {
    val channels = mutableMapOf<String, Any>()
    val morePages = ArrayDeque<Any>()
    val playlists = mutableMapOf<String, Any>()

    override suspend fun channel(channelId: String): ChannelPage = when (val answer = channels[channelId]) {
        is Throwable -> throw answer
        is ChannelPage -> answer
        else -> error("No channel $channelId")
    }

    override suspend fun channelVideosMore(page: PageToken): VideoPage = when (val answer = morePages.removeFirstOrNull()) {
        is Throwable -> throw answer
        is VideoPage -> answer
        else -> VideoPage(emptyList(), null)
    }

    override suspend fun playlist(playlistId: String): PlaylistPage = when (val answer = playlists[playlistId]) {
        is Throwable -> throw answer
        is PlaylistPage -> answer
        else -> error("No playlist $playlistId")
    }

    override suspend fun playlistMore(page: PageToken): VideoPage = channelVideosMore(page)
}

fun testChannelPage(id: String = "UC" + "c".repeat(22), videos: List<VideoSummary> = listOf(testVideoSummary("aaaaaaaaaaa")), next: PageToken? = null) =
    ChannelPage(
        channel = ChannelDetails(id, "Channel $id", emptyList(), emptyList(), 1_000, "About", false),
        videos = VideoPage(videos, next),
    )
