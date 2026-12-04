package com.utube.core.ui.music

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.utube.core.extractor.model.Thumbnail
import com.utube.core.extractor.music.MusicItem
import com.utube.core.extractor.music.MusicSection
import com.utube.core.extractor.music.artistsText
import com.utube.core.extractor.music.artworkUrl
import com.utube.core.ui.R
import com.utube.core.ui.format.formatDuration

/** Queue actions in every song's ⋮ menu; the music app shell implements them. */
interface SongActions {
    fun playNext(song: MusicItem.Song)
    fun addToQueue(song: MusicItem.Song)
    fun startRadio(song: MusicItem.Song)
    fun download(song: MusicItem.Song)
}

/** Cross-screen navigation for music items; the app shell provides it. */
interface MusicNavigator {
    fun openAlbum(browseId: String)
    fun openArtist(browseId: String)
    fun openPlaylist(browseId: String)
}

val LocalSongActions = staticCompositionLocalOf<SongActions?> { null }
val LocalMusicNavigator = staticCompositionLocalOf<MusicNavigator?> { null }

/** Opens albums, artists and playlists; songs go to [onSong]. */
@Composable
fun rememberItemClick(onSong: (MusicItem.Song) -> Unit): (MusicItem) -> Unit {
    val navigator = LocalMusicNavigator.current
    return remember(navigator, onSong) {
        { item ->
            when (item) {
                is MusicItem.Song -> onSong(item)
                is MusicItem.Album -> navigator?.openAlbum(item.browseId)
                is MusicItem.Artist -> navigator?.openArtist(item.browseId)
                is MusicItem.Playlist -> navigator?.openPlaylist(item.browseId)
            }
        }
    }
}

@Composable
fun Artwork(
    thumbnails: List<Thumbnail>,
    size: Dp,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(4.dp),
) {
    // Ask for twice the dp size: a fair stand-in for pixels on today's screens.
    val url = remember(thumbnails, size) { thumbnails.artworkUrl((size.value * 2.5f).toInt()) }
    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
    )
}

/** "Artist • Album", "Album • Artist • 2013", "66M monthly audience"… */
fun MusicItem.subtitle(): String = when (this) {
    is MusicItem.Song -> listOfNotNull(artistsText.ifBlank { null }, album?.name ?: playsText).joinToString(" • ")
    is MusicItem.Album -> listOfNotNull(kindText, artists.joinToString(", ") { it.name }.ifBlank { null }, year).joinToString(" • ")
    is MusicItem.Artist -> subtitle.orEmpty()
    is MusicItem.Playlist -> subtitle.orEmpty()
}

/**
 * A song row: artwork (or the track number on album pages), title, credits and the ⋮ menu.
 * [highlighted] marks the playing song.
 */
@Composable
fun SongRow(
    song: MusicItem.Song,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trackNumber: Int? = null,
    subtitle: String = song.subtitle(),
    highlighted: Boolean = false,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
    ) {
        if (trackNumber != null) {
            Text(
                trackNumber.toString(),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(32.dp),
            )
        } else {
            Artwork(song.thumbnails, 48.dp)
        }
        Column(
            Modifier
                .weight(1f)
                .padding(start = 16.dp),
        ) {
            Text(
                song.title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val detail = listOfNotNull(
                subtitle.ifBlank { null },
                song.durationSeconds?.takeIf { trackNumber != null }?.let { formatDuration(it.toLong()) },
            ).joinToString(" • ")
            if (detail.isNotEmpty()) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        SongMenu(song)
    }
}

/** The ⋮ menu: queue actions and the song's album and artist. */
@Composable
fun SongMenu(song: MusicItem.Song) {
    val actions = LocalSongActions.current
    val navigator = LocalMusicNavigator.current
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Outlined.MoreVert, stringResource(R.string.core_ui_more_options))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            @Composable
            fun entry(icon: ImageVector, label: Int, action: () -> Unit) = DropdownMenuItem(
                text = { Text(stringResource(label)) },
                leadingIcon = { Icon(icon, contentDescription = null) },
                onClick = {
                    open = false
                    action()
                },
            )
            if (actions != null) {
                entry(Icons.Outlined.Sensors, R.string.core_ui_start_radio) { actions.startRadio(song) }
                entry(Icons.AutoMirrored.Outlined.PlaylistPlay, R.string.core_ui_play_next) { actions.playNext(song) }
                entry(Icons.AutoMirrored.Outlined.PlaylistAdd, R.string.core_ui_add_to_queue) { actions.addToQueue(song) }
                entry(Icons.Outlined.Download, R.string.core_ui_download) { actions.download(song) }
            }
            if (navigator != null) {
                song.album?.let { album -> entry(Icons.Outlined.Album, R.string.core_ui_go_to_album) { navigator.openAlbum(album.id) } }
                song.artists.firstNotNullOfOrNull { it.id }?.let { id ->
                    entry(Icons.Outlined.Person, R.string.core_ui_go_to_artist) { navigator.openArtist(id) }
                }
            }
        }
    }
}

/** A non-song result row (album, artist, playlist) in search. */
@Composable
fun MusicItemRow(item: MusicItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    if (item is MusicItem.Song) return SongRow(item, onClick, modifier)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Artwork(item.thumbnails, 56.dp, shape = if (item is MusicItem.Artist) CircleShape else RoundedCornerShape(4.dp))
        Column(
            Modifier
                .weight(1f)
                .padding(start = 16.dp),
        ) {
            Text(item.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                item.subtitle(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** A carousel tile: square artwork (round for artists), title, subtitle. */
@Composable
fun MusicTile(item: MusicItem, onClick: () -> Unit, modifier: Modifier = Modifier, width: Dp = 150.dp) {
    Column(
        modifier
            .width(width)
            .clickable(onClick = onClick),
    ) {
        Artwork(
            item.thumbnails,
            width,
            shape = if (item is MusicItem.Artist) CircleShape else RoundedCornerShape(6.dp),
        )
        Text(
            item.title,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            item.subtitle(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun ShelfHeader(title: String, modifier: Modifier = Modifier, onMore: (() -> Unit)? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 4.dp, top = 24.dp, bottom = 8.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (onMore != null) TextButton(onClick = onMore) { Text(stringResource(R.string.core_ui_more)) }
    }
}

/**
 * One shelf, laid out like YouTube Music: song shelves (Quick picks, Top songs) as a swipeable
 * grid of four rows, everything else as a carousel of tiles.
 */
@Composable
fun MusicShelf(
    section: MusicSection,
    onItemClick: (MusicItem) -> Unit,
    modifier: Modifier = Modifier,
    onMore: (() -> Unit)? = null,
) {
    Column(modifier) {
        section.title?.let { ShelfHeader(it, onMore = onMore) }
        if (section.isSongList) {
            val rows = minOf(4, section.items.size)
            val columnWidth = (LocalConfiguration.current.screenWidthDp * 0.88f).dp
            LazyHorizontalGrid(
                rows = GridCells.Fixed(rows),
                modifier = Modifier.height(64.dp * rows),
            ) {
                // Positional keys: shelves occasionally repeat a song.
                items(section.items) { item ->
                    SongRow(item as MusicItem.Song, onClick = { onItemClick(item) }, modifier = Modifier.width(columnWidth))
                }
            }
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(section.items) { item ->
                    MusicTile(item, onClick = { onItemClick(item) })
                }
            }
        }
    }
}

/** Stable list key across item kinds. */
fun MusicItem.key(): String = when (this) {
    is MusicItem.Song -> "s:$videoId"
    is MusicItem.Album -> "a:$browseId"
    is MusicItem.Artist -> "r:$browseId"
    is MusicItem.Playlist -> "p:$browseId"
}
