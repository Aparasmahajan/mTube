package com.utube.feature.downloads

import com.utube.core.download.DownloadState
import com.utube.core.testing.FakeDownloadManager
import com.utube.core.testing.MainDispatcherRule
import com.utube.core.testing.testDownload
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DownloadsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val manager = FakeDownloadManager()

    @Test
    fun items_followTheManager_andDeleteRemoves() = runTest {
        val viewModel = DownloadsViewModel(manager)
        assertNull(viewModel.items.value)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.items.collect {} }
        manager.all.value = listOf(testDownload("a"), testDownload("b", DownloadState.FAILED))

        assertEquals(listOf("a", "b"), viewModel.items.value?.map { it.videoId })

        viewModel.retry("b")
        viewModel.delete("a")

        assertEquals(listOf("b"), manager.retried)
        assertEquals(listOf("b"), viewModel.items.value?.map { it.videoId })
    }
}
