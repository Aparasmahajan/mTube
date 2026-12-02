package com.utube.feature.settings

import com.utube.core.data.model.ThemeMode
import com.utube.core.data.model.UserPreferences
import com.utube.core.data.repository.UserPreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repository = FakeUserPreferencesRepository()

    @Test
    fun uiState_isLoadingUntilCollected() {
        assertEquals(SettingsUiState.Loading, SettingsViewModel(repository).uiState.value)
    }

    @Test
    fun uiState_reflectsRepository() = runTest {
        val viewModel = SettingsViewModel(repository)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        assertEquals(SettingsUiState.Ready(UserPreferences()), viewModel.uiState.value)
    }

    @Test
    fun actions_updateRepositoryAndState() = runTest {
        val viewModel = SettingsViewModel(repository)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        viewModel.setThemeMode(ThemeMode.DARK)
        viewModel.setAmoled(true)
        viewModel.setDynamicColor(false)

        val expected = UserPreferences(themeMode = ThemeMode.DARK, amoled = true, dynamicColor = false)
        assertEquals(expected, repository.preferences.value)
        assertEquals(SettingsUiState.Ready(expected), viewModel.uiState.value)
    }
}

private class FakeUserPreferencesRepository : UserPreferencesRepository {
    override val preferences = MutableStateFlow(UserPreferences())

    override suspend fun setThemeMode(mode: ThemeMode) = preferences.update { it.copy(themeMode = mode) }

    override suspend fun setAmoled(enabled: Boolean) = preferences.update { it.copy(amoled = enabled) }

    override suspend fun setDynamicColor(enabled: Boolean) = preferences.update { it.copy(dynamicColor = enabled) }
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
    private val dispatcher: TestDispatcher = UnconfinedTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) = Dispatchers.setMain(dispatcher)

    override fun finished(description: Description) = Dispatchers.resetMain()
}
