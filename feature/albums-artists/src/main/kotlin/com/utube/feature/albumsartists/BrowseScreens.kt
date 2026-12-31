package com.utube.feature.albumsartists

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.LibraryAddCheck
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.LibraryAdd
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.utube.core.extractor.music.ArtistCredit
import com.utube.core.extractor.music.MusicItem
import com.utube.core.extractor.music.MusicSection
import com.utube.core.extractor.music.artworkUrl
import com.utube.core.ui.component.ErrorState
import com.utube.core.ui.component.LoadingState
import com.utube.core.ui.component.OnNearEnd
import com.utube.core.ui.component.PagingFooter
import com.utube.core.ui.music.Artwork
import com.utube.core.ui.music.LocalMusicNavigator
import com.utube.core.ui.music.MusicShelf
import com.utube.core.ui.music.ShelfHeader
import com.utube.core.ui.music.SongRow
import com.utube.core.ui.music.rememberItemClick

@Composable
private fun <T> PageContent(
    viewModel: BrowsePageViewModel<T>,
    modifier: Modifier,
    content: @Composable (T) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    when (val current = state) {
        PageState.Loading -> LoadingState(modifier)
        is PageState.Error -> ErrorState(current.error, onRetry = viewModel::retry, modifier = modifier)
        is PageState.Ready -> content(current.page)
    }
}

@Composable
internal fun AlbumScreen(modifier: Modifier = Modifier, viewModel: AlbumViewModel = hiltViewModel()) {
    val download by viewModel.download.collectAsStateWithLifecycle()
    val isSaved by viewModel.isSaved.collectAsStateWithLifecycle()
    PageContent(viewModel, modifier) { album ->
        val onItemClick = rememberItemClick(viewModel::playOther)
        LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                CollectionHeader(
                    artwork = { Artwork(album.thumbnails, 240.dp, shape = RoundedCornerShape(8.dp)) },
                    title = album.title,
                    credits = album.artists,
                    lines = listOfNotNull(listOfNotNull(album.kindText, album.year).joinToString(" • ").ifBlank { null }, album.summary),
                    description = album.description,
                    onPlay = { viewModel.play() },
                    onShuffle = viewModel::shuffle,
                    download = download,
                    onDownload = viewModel::downloadAll,
                    isSaved = isSaved,
                    onToggleSaved = viewModel::toggleSaved,
                )
            }
            itemsIndexed(album.tracks) { index, song ->
                SongRow(
                    song,
                    onClick = { viewModel.play(index) },
                    trackNumber = index + 1,
                    subtitle = song.artists.joinToString(", ") { it.name }.takeIf { song.artists != album.artists }.orEmpty(),
                )
            }
            shelves(album.sections, onItemClick)
        }
    }
}

@Composable
internal fun MusicPlaylistScreen(modifier: Modifier = Modifier, viewModel: MusicPlaylistViewModel = hiltViewModel()) {
    val paging by viewModel.paging.collectAsStateWithLifecycle()
    val download by viewModel.download.collectAsStateWithLifecycle()
    val isSaved by viewModel.isSaved.collectAsStateWithLifecycle()
    PageContent(viewModel, modifier) { playlist ->
        val listState = rememberLazyListState()
        listState.OnNearEnd(onNearEnd = viewModel::loadMore)
        LazyColumn(modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                CollectionHeader(
                    artwork = { Artwork(playlist.thumbnails, 240.dp, shape = RoundedCornerShape(8.dp)) },
                    title = playlist.title,
                    credits = emptyList(),
                    lines = listOfNotNull(playlist.author, playlist.subtitle, playlist.summary),
                    description = playlist.description,
                    onPlay = { viewModel.play() },
                    onShuffle = viewModel::shuffle,
                    download = download,
                    onDownload = viewModel::downloadAll,
                    isSaved = isSaved,
                    onToggleSaved = viewModel::toggleSaved,
                )
            }
            itemsIndexed(playlist.tracks) { index, song ->
                SongRow(song, onClick = { viewModel.play(index) })
            }
            if (playlist.continuation != null || paging.error != null) {
                item { PagingFooter(isLoading = paging.isLoadingMore, error = paging.error, onRetry = viewModel::loadMore) }
            }
        }
    }
}

@Composable
internal fun ArtistScreen(modifier: Modifier = Modifier, viewModel: ArtistViewModel = hiltViewModel()) {
    val isSaved by viewModel.isSaved.collectAsStateWithLifecycle()
    PageContent(viewModel, modifier) { artist ->
        val onItemClick = rememberItemClick(viewModel::play)
        LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f),
                ) {
                    AsyncImage(
                        model = artist.thumbnails.artworkUrl(1080),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.5f to Color.Transparent,
                                    1f to MaterialTheme.colorScheme.background,
                                ),
                            ),
                    )
                    Text(
                        artist.name,
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 16.dp),
                    )
                }
            }
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    (artist.audienceText ?: artist.subscribersText?.let { stringResource(R.string.feature_music_subscribers, it) })?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp)) {
                        if (artist.shuffle != null) {
                            ActionButton(Icons.Outlined.Shuffle, R.string.feature_music_shuffle, primary = true, onClick = { viewModel.shuffle() })
                        }
                        if (artist.radio != null) {
                            ActionButton(Icons.Outlined.Sensors, R.string.feature_music_radio, primary = false, onClick = { viewModel.radio() })
                        }
                        SaveButton(isSaved, viewModel::toggleSaved)
                    }
                    artist.description?.let { ExpandableText(it, Modifier.padding(top = 12.dp)) }
                }
            }
            artist.sections.forEach { section ->
                if (section.isSongList) {
                    val songs = section.items.filterIsInstance<MusicItem.Song>()
                    section.title?.let { title ->
                        item {
                            val navigator = LocalMusicNavigator.current
                            ShelfHeader(title, onMore = section.more?.let { more -> { navigator?.openMore(more) } })
                        }
                    }
                    itemsIndexed(songs) { index, song -> SongRow(song, onClick = { viewModel.playTopSong(songs, index) }) }
                } else {
                    item { MusicShelf(section, onItemClick) }
                }
            }
        }
    }
}

private fun LazyListScope.shelves(sections: List<MusicSection>, onItemClick: (MusicItem) -> Unit) {
    sections.forEach { section -> item { MusicShelf(section, onItemClick) } }
}

/** Album and playlist header: centered artwork, title, credits, Play, Shuffle and Download. */
@Composable
private fun CollectionHeader(
    artwork: @Composable () -> Unit,
    title: String,
    credits: List<ArtistCredit>,
    lines: List<String>,
    description: String?,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    download: CollectionDownload,
    onDownload: () -> Unit,
    isSaved: Boolean,
    onToggleSaved: () -> Unit,
) {
    val navigator = LocalMusicNavigator.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        artwork()
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 16.dp),
        )
        if (credits.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.Center, modifier = Modifier.padding(top = 4.dp)) {
                credits.forEachIndexed { index, credit ->
                    Text(
                        credit.name + if (index < credits.lastIndex) ", " else "",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = credit.id?.let { id -> Modifier.clickable { navigator?.openArtist(id) } } ?: Modifier,
                    )
                }
            }
        }
        lines.forEach { line ->
            Text(
                line,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(top = 16.dp),
        ) {
            ActionButton(Icons.Filled.PlayArrow, R.string.feature_music_play, primary = true, onClick = onPlay)
            ActionButton(Icons.Outlined.Shuffle, R.string.feature_music_shuffle, primary = false, onClick = onShuffle)
            SaveButton(isSaved, onToggleSaved)
            CollectionDownloadButton(download, onDownload)
        }
        if (download.isDownloading) {
            Text(
                stringResource(R.string.feature_music_downloading_count, download.saved, download.total),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        description?.let { ExpandableText(it, Modifier.padding(top = 12.dp)) }
    }
}

/** Keeps the page in the library, or takes it out. */
@Composable
private fun SaveButton(isSaved: Boolean, onToggle: () -> Unit) {
    OutlinedIconButton(onClick = onToggle) {
        Icon(
            if (isSaved) Icons.Filled.LibraryAddCheck else Icons.Outlined.LibraryAdd,
            stringResource(if (isSaved) R.string.feature_music_unsave else R.string.feature_music_save),
        )
    }
}

/** Download everything; shows progress while saving and a check once all of it is saved. */
@Composable
internal fun CollectionDownloadButton(download: CollectionDownload, onDownload: () -> Unit) {
    OutlinedIconButton(onClick = onDownload, enabled = !download.isComplete && !download.isDownloading) {
        when {
            download.isComplete -> Icon(Icons.Filled.DownloadDone, stringResource(R.string.feature_music_downloaded))
            download.isDownloading -> CircularProgressIndicator(
                progress = { if (download.total > 0) download.saved.toFloat() / download.total else 0f },
                modifier = Modifier.size(22.dp),
                strokeWidth = 2.dp,
            )
            else -> Icon(Icons.Outlined.Download, stringResource(R.string.feature_music_download))
        }
    }
}

@Composable
internal fun ActionButton(icon: ImageVector, label: Int, primary: Boolean, onClick: () -> Unit) {
    val content: @Composable () -> Unit = {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Text(stringResource(label), modifier = Modifier.padding(start = 6.dp))
    }
    if (primary) {
        Button(
            onClick = onClick,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.onSurface,
                contentColor = MaterialTheme.colorScheme.surface,
            ),
        ) { content() }
    } else {
        OutlinedButton(onClick = onClick) { content() }
    }
}

@Composable
private fun ExpandableText(text: String, modifier: Modifier = Modifier) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier
            .fillMaxWidth()
            .animateContentSize()
            .clickable { expanded = !expanded },
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = if (expanded) Int.MAX_VALUE else 3,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            stringResource(if (expanded) R.string.feature_music_less_description else R.string.feature_music_more_description),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}
