package com.utube.feature.albumsartists

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.utube.core.data.io.PlaylistFiles
import com.utube.core.data.model.ImportList
import com.utube.core.data.model.ImportProgress
import com.utube.core.data.model.ImportSong
import com.utube.core.data.repository.LinkException
import com.utube.core.data.repository.PlaylistImporter
import com.utube.core.ui.component.LoadingState
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.InputStream
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where choosing what to import is at; from there on it's [PlaylistImporter.progress]. */
sealed interface ImportStep {
    data class Ask(val error: Int? = null) : ImportStep
    data object Reading : ImportStep
    data class Choose(val lists: List<ImportList>) : ImportStep
}

@HiltViewModel
class ImportViewModel @Inject constructor(private val importer: PlaylistImporter) : ViewModel() {
    val progress: StateFlow<ImportProgress?> = importer.progress

    private val _step = MutableStateFlow<ImportStep>(ImportStep.Ask())
    val step = _step.asStateFlow()

    fun readLink(link: String) = read {
        try {
            listOf(importer.read(link.trim()))
        } catch (e: LinkException) {
            return@read fail(
                when (e.reason) {
                    LinkException.Reason.NOT_A_PLAYLIST_LINK -> R.string.feature_music_import_no_link
                    LinkException.Reason.NOT_FOUND -> R.string.feature_music_import_not_found
                    LinkException.Reason.NO_CONNECTION -> R.string.feature_music_import_offline
                    LinkException.Reason.REFUSED -> R.string.feature_music_import_refused
                },
            )
        }
    }

    /** [open] gives the file and its name. */
    fun readFile(open: () -> Pair<InputStream, String>) = read {
        try {
            withContext(Dispatchers.IO) {
                val (stream, name) = open()
                stream.use { PlaylistFiles.read(it, name) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail(R.string.feature_music_import_bad_file)
        }
    }

    private fun fail(message: Int): List<ImportList>? {
        _step.value = ImportStep.Ask(message)
        return null
    }

    private fun read(lists: suspend () -> List<ImportList>?) {
        _step.value = ImportStep.Reading
        viewModelScope.launch {
            val found = lists() ?: return@launch
            if (found.size == 1) start(found) else _step.value = ImportStep.Choose(found)
        }
    }

    fun start(lists: List<ImportList>) {
        importer.start(lists)
        _step.value = ImportStep.Ask()
    }

    fun back() {
        _step.value = ImportStep.Ask()
    }

    fun pause() = importer.pause()

    fun resume() = importer.resume()

    fun close() = importer.close()
}

/** Playlists from YouTube, Spotify and files into the library. */
@Composable
internal fun ImportScreen(onSongList: (Long) -> Unit, modifier: Modifier = Modifier, viewModel: ImportViewModel = hiltViewModel()) {
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val step by viewModel.step.collectAsStateWithLifecycle()
    val running = progress
    Column(modifier.fillMaxSize().imePadding()) {
        when (val now = step) {
            ImportStep.Reading -> LoadingState()
            is ImportStep.Choose -> Choose(now.lists, viewModel::start, viewModel::back)
            is ImportStep.Ask -> if (running != null) Progress(running, viewModel, onSongList) else Ask(now.error, viewModel)
        }
    }
}

@Composable
private fun Ask(error: Int?, viewModel: ImportViewModel) {
    var link by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.readFile { open(context.applicationContext, uri) }
    }
    val submit = { if (link.isNotBlank()) viewModel.readLink(link) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (error != null) Failure(error)
        Heading(R.string.feature_music_import_from_link)
        Explanation(R.string.feature_music_import_link_help)
        OutlinedTextField(
            link,
            onValueChange = { link = it },
            singleLine = true,
            label = { Text(stringResource(R.string.feature_music_import_link)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { submit() }),
            // A real keyboard's Enter counts once it's let go: the field is gone after that, and the Back
            // button, next in line for the focus, would take the rest of the key press for a click.
            modifier = Modifier.fillMaxWidth().onPreviewKeyEvent { event ->
                val isEnter = event.key == Key.Enter || event.key == Key.NumPadEnter
                if (isEnter && event.type == KeyEventType.KeyUp) submit()
                isEnter
            },
        )
        Button(onClick = { submit() }, enabled = link.isNotBlank()) { Text(stringResource(R.string.feature_music_import_start)) }
        Heading(R.string.feature_music_import_from_file, Modifier.padding(top = 16.dp))
        Explanation(R.string.feature_music_import_file_help)
        // Files from a download or a chat come with all sorts of types, so none is ruled out.
        OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text(stringResource(R.string.feature_music_import_choose_file)) }
    }
}

private fun open(context: Context, uri: Uri): Pair<InputStream, String> {
    val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    return checkNotNull(context.contentResolver.openInputStream(uri)) { "Cannot open $uri" } to name.orEmpty()
}

@Composable
private fun Choose(lists: List<ImportList>, onStart: (List<ImportList>) -> Unit, onBack: () -> Unit) {
    var chosen by rememberSaveable(lists) { mutableStateOf(lists.indices.toList()) }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 8.dp)) {
            itemsIndexed(lists) { index, list ->
                val isChosen = index in chosen
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(isChosen, role = Role.Checkbox) { chosen = if (it) (chosen + index).sorted() else chosen - index }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Checkbox(isChosen, onCheckedChange = null)
                    TwoLines(list.name, songCount(list.songs.size), Modifier.padding(start = 16.dp))
                }
            }
        }
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onStart(chosen.map(lists::get)) }, enabled = chosen.isNotEmpty()) { Text(stringResource(R.string.feature_music_import_start)) }
            TextButton(onClick = onBack) { Text(stringResource(android.R.string.cancel)) }
        }
    }
}

@Composable
private fun Progress(progress: ImportProgress, viewModel: ImportViewModel, onSongList: (Long) -> Unit) {
    val status = progress.status
    val isDone = status == ImportProgress.Status.DONE
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (isDone && progress.playlistIds.size != 1) stringResource(R.string.feature_music_import_done) else progress.name, style = MaterialTheme.typography.titleLarge)
                if (isDone) {
                    Text(stringResource(R.string.feature_music_import_result, progress.added, progress.total))
                } else {
                    LinearProgressIndicator(
                        progress = { progress.done.toFloat() / progress.total.coerceAtLeast(1) },
                        // The theme's own is as bright as the bar.
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        drawStopIndicator = {},
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(stringResource(R.string.feature_music_import_progress, progress.done, progress.total))
                }
                when (status) {
                    ImportProgress.Status.RUNNING -> Explanation(R.string.feature_music_import_slow)
                    ImportProgress.Status.NO_CONNECTION -> Failure(R.string.feature_music_import_lost)
                    ImportProgress.Status.REFUSED -> Failure(R.string.feature_music_import_refused)
                    else -> Unit
                }
                if (progress.isCutOff) Explanation(R.string.feature_music_import_cut_off)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    when {
                        isDone -> {
                            progress.playlistIds.singleOrNull()?.let { id ->
                                Button(onClick = { onSongList(id) }) { Text(stringResource(R.string.feature_music_import_open)) }
                            }
                            OutlinedButton(onClick = viewModel::close) { Text(stringResource(R.string.feature_music_import_another)) }
                        }
                        status == ImportProgress.Status.RUNNING -> OutlinedButton(onClick = viewModel::pause) { Text(stringResource(R.string.feature_music_import_pause)) }
                        else -> {
                            Button(onClick = viewModel::resume) { Text(stringResource(R.string.feature_music_import_resume)) }
                            OutlinedButton(onClick = viewModel::close) { Text(stringResource(R.string.feature_music_import_stop)) }
                        }
                    }
                }
            }
        }
        if (progress.missing.isNotEmpty()) {
            item { Heading(R.string.feature_music_import_missing, Modifier.padding(top = 12.dp)) }
            items(progress.missing) { song -> Missing(song) }
        }
    }
}

@Composable
private fun Missing(song: ImportSong) {
    if (song.title.isEmpty()) {
        TwoLines(stringResource(R.string.feature_music_import_gone), song.videoId.orEmpty())
    } else {
        TwoLines(song.title, song.artists)
    }
}

@Composable
private fun TwoLines(first: String, second: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(first, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (second.isNotEmpty()) {
            Text(second, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Heading(text: Int, modifier: Modifier = Modifier) = Text(stringResource(text), style = MaterialTheme.typography.titleMedium, modifier = modifier)

@Composable
private fun Failure(text: Int) = Text(stringResource(text), color = MaterialTheme.colorScheme.error)

@Composable
private fun Explanation(text: Int) = Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
