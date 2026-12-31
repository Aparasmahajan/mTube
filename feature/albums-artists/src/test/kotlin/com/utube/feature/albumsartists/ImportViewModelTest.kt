package com.utube.feature.albumsartists

import com.utube.core.data.model.ImportList
import com.utube.core.data.model.ImportProgress
import com.utube.core.data.model.ImportSong
import com.utube.core.data.repository.LinkException
import com.utube.core.data.repository.PlaylistImporter
import com.utube.core.testing.MainDispatcherRule
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ImportViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val importer = object : PlaylistImporter {
        override val progress = MutableStateFlow<ImportProgress?>(null)
        var answer: Result<ImportList> = Result.success(ImportList("Mix", listOf(ImportSong("A", "B"))))
        val links = mutableListOf<String>()
        val started = mutableListOf<List<ImportList>>()

        override suspend fun read(link: String): ImportList {
            links += link
            return answer.getOrThrow()
        }

        override fun start(lists: List<ImportList>) {
            started += lists
        }

        override fun pause() = Unit
        override fun resume() = Unit
        override fun close() = Unit
    }
    private val viewModel = ImportViewModel(importer)

    private fun file(text: String, name: String = "x.csv") = runBlocking {
        viewModel.readFile { text.byteInputStream() to name }
        viewModel.step.first { it != ImportStep.Reading }
    }

    @Test
    fun aLink_isImportedRightAway() {
        viewModel.readLink(" https://x ")

        assertEquals(listOf("https://x"), importer.links)
        assertEquals("Mix", importer.started.single().single().name)
        assertEquals(ImportStep.Ask(), viewModel.step.value)
    }

    @Test
    fun aLinkThatDoesntWork_saysWhy() {
        importer.answer = Result.failure(LinkException(LinkException.Reason.NOT_FOUND))

        viewModel.readLink("https://x")

        assertEquals(ImportStep.Ask(R.string.feature_music_import_not_found), viewModel.step.value)
        assertTrue(importer.started.isEmpty())
    }

    @Test
    fun aFileOfSeveralPlaylists_letsTheListenerChoose() {
        val step = file("Track name,Artist name,Playlist name\nA,X,One\nB,Y,Two\n") as ImportStep.Choose
        assertEquals(listOf("One", "Two"), step.lists.map { it.name })

        viewModel.start(step.lists.take(1))
        assertEquals("One", importer.started.single().single().name)
        assertEquals(ImportStep.Ask(), viewModel.step.value)
    }

    @Test
    fun aFileWithoutPlaylists_orThatWontOpen_isRefused() {
        assertEquals(ImportStep.Ask(R.string.feature_music_import_bad_file), file("nothing here"))

        viewModel.readFile { throw IOException("gone") }
        assertEquals(ImportStep.Ask(R.string.feature_music_import_bad_file), runBlocking { viewModel.step.first { it != ImportStep.Reading } })
    }
}
