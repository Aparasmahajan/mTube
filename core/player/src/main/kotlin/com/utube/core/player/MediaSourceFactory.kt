package com.utube.core.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.utube.core.data.model.AudioQuality
import com.utube.core.extractor.YouTubeIds
import com.utube.core.extractor.model.ResolvedVideo
import com.utube.core.network.UserAgents
import com.utube.core.player.music.SongCache
import javax.inject.Inject
import okhttp3.OkHttpClient

/** Turns a [ResolvedVideo] into an ExoPlayer [MediaSource], following [planPlayback]. */
@OptIn(UnstableApi::class)
internal class MediaSourceFactory @Inject constructor(
    client: OkHttpClient,
    private val codecs: CodecSupport,
) {
    // googlevideo accepts this UA for the stream URLs NewPipe returns (checked by LiveExtractionTest).
    private val dataSources: DataSource.Factory = OkHttpDataSource.Factory(client).setUserAgent(UserAgents.DESKTOP)

    fun create(video: ResolvedVideo): MediaSource = create(planPlayback(video, codecs), video, mediaItem(video))

    /** Sound and picture of [video], published as [item] (a music queue entry showing its video). */
    fun create(video: ResolvedVideo, item: MediaItem): MediaSource = create(planPlayback(video, codecs), video, item)

    /** Only the sound of [video], published as [item] (the music app's queue entry), at [quality] and kept in [cache]. */
    fun createAudioOnly(video: ResolvedVideo, item: MediaItem, quality: AudioQuality? = null, cache: SongCache? = null): MediaSource =
        create(planAudioOnly(video, codecs, quality), video, item, cache?.through(dataSources, video.details.id) ?: dataSources)

    /** The file at [url], published as [item]; kept in [cache] when given. */
    fun createFile(url: String, item: MediaItem, cache: SongCache? = null): MediaSource =
        progressive(item, url, cache?.through(dataSources, item.mediaId) ?: dataSources)

    /** [files]: where whole files are read from; playlists of small pieces always come from the network. */
    private fun create(plan: PlaybackPlan, video: ResolvedVideo, item: MediaItem, files: DataSource.Factory = dataSources): MediaSource {
        return when (plan) {
            is PlaybackPlan.LocalDash -> {
                val manifest = DashManifestParser().parse(Uri.parse(YouTubeIds.watchUrl(video.details.id)), plan.manifest.byteInputStream())
                DashMediaSource.Factory(files).createMediaSource(manifest, item)
            }
            is PlaybackPlan.Hls -> HlsMediaSource.Factory(dataSources)
                .createMediaSource(item.buildUpon().setUri(plan.url).setMimeType(MimeTypes.APPLICATION_M3U8).build())
            is PlaybackPlan.RemoteDash -> DashMediaSource.Factory(dataSources)
                .createMediaSource(item.buildUpon().setUri(plan.url).setMimeType(MimeTypes.APPLICATION_MPD).build())
            is PlaybackPlan.Progressive -> progressive(item, plan.url, files)
            is PlaybackPlan.Merged -> MergingMediaSource(progressive(item, plan.videoUrl), progressive(item, plan.audioUrl))
            is PlaybackPlan.AudioOnly -> progressive(item, plan.url, files)
        }
    }

    private fun progressive(item: MediaItem, url: String, files: DataSource.Factory = dataSources): MediaSource =
        ProgressiveMediaSource.Factory(files).createMediaSource(item.buildUpon().setUri(url).build())

    private fun mediaItem(video: ResolvedVideo): MediaItem {
        val details = video.details
        val artwork = details.thumbnails.maxByOrNull { it.width }?.url
        return MediaItem.Builder()
            .setMediaId(details.id)
            .setUri(YouTubeIds.watchUrl(details.id))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(details.title)
                    .setArtist(details.channel.name)
                    .setArtworkUri(artwork?.let(Uri::parse))
                    .build(),
            )
            .build()
    }
}
