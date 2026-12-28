package com.utube.core.player.music

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.utube.core.extractor.model.Thumbnail
import com.utube.core.extractor.music.AlbumRef
import com.utube.core.extractor.music.ArtistCredit
import com.utube.core.extractor.music.MusicItem
import com.utube.core.extractor.music.artistsText
import com.utube.core.extractor.music.artworkUrl

/** One entry in the music queue. */
data class MusicTrack(
    val videoId: String,
    val title: String,
    /** Display credit, e.g. "Daft Punk, Julian Casablancas". */
    val artists: String,
    val artistId: String? = null,
    val album: String? = null,
    val albumId: String? = null,
    val artworkUrl: String? = null,
    val durationSeconds: Int? = null,
    val isVideo: Boolean = false,
    /** The music video playing in place of the song's own sound; null for sound only. */
    val pictureId: String? = null,
)

/** Back to a catalogue song, to like it or put it in a playlist. */
fun MusicTrack.toSong(): MusicItem.Song = MusicItem.Song(
    videoId = videoId,
    title = title,
    artists = if (artists.isEmpty()) emptyList() else listOf(ArtistCredit(artistId, artists)),
    album = album?.let { name -> albumId?.let { AlbumRef(it, name) } },
    durationSeconds = durationSeconds,
    thumbnails = listOfNotNull(artworkUrl?.let { Thumbnail(it, ARTWORK_SIZE, ARTWORK_SIZE) }),
    isVideo = isVideo,
)

fun MusicItem.Song.toTrack(): MusicTrack = MusicTrack(
    videoId = videoId,
    title = title,
    artists = artistsText,
    artistId = artists.firstNotNullOfOrNull { it.id },
    album = album?.name,
    albumId = album?.id,
    artworkUrl = thumbnails.artworkUrl(ARTWORK_SIZE),
    durationSeconds = durationSeconds,
    isVideo = isVideo,
)

private const val ARTWORK_SIZE = 544

internal fun MusicTrack.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(videoId)
    // Never fetched: the music source factory resolves the stream from the media id.
    .setUri(Uri.parse("utube-music://$videoId"))
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artists)
            .setAlbumTitle(album)
            .setArtworkUri(artworkUrl?.let(Uri::parse))
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .setExtras(
                Bundle().apply {
                    putString(EXTRA_ARTIST_ID, artistId)
                    putString(EXTRA_ALBUM_ID, albumId)
                    putInt(EXTRA_DURATION, durationSeconds ?: -1)
                    putBoolean(EXTRA_VIDEO, isVideo)
                    putString(EXTRA_PICTURE, pictureId)
                },
            )
            .build(),
    )
    .build()

internal fun MediaItem.toTrack(): MusicTrack {
    val metadata = mediaMetadata
    val extras = metadata.extras
    return MusicTrack(
        videoId = mediaId,
        title = metadata.title?.toString().orEmpty(),
        artists = metadata.artist?.toString().orEmpty(),
        artistId = extras?.getString(EXTRA_ARTIST_ID),
        album = metadata.albumTitle?.toString(),
        albumId = extras?.getString(EXTRA_ALBUM_ID),
        artworkUrl = metadata.artworkUri?.toString(),
        durationSeconds = extras?.getInt(EXTRA_DURATION, -1)?.takeIf { it >= 0 },
        isVideo = extras?.getBoolean(EXTRA_VIDEO) ?: false,
        pictureId = extras?.getString(EXTRA_PICTURE),
    )
}

private const val EXTRA_ARTIST_ID = "utube.artistId"
private const val EXTRA_ALBUM_ID = "utube.albumId"
private const val EXTRA_DURATION = "utube.durationSeconds"
private const val EXTRA_VIDEO = "utube.isVideo"
private const val EXTRA_PICTURE = "utube.pictureId"
