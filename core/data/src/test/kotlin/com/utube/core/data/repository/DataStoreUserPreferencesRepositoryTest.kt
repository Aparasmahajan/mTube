package com.utube.core.data.repository

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.utube.core.data.model.ThemeMode
import com.utube.core.data.model.UserPreferences
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DataStoreUserPreferencesRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun TestScope.repository() = DataStoreUserPreferencesRepository(
        PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { File(tmp.root, "test.preferences_pb") },
        ),
    )

    @Test
    fun emptyStore_emitsDefaults() = runTest {
        assertEquals(UserPreferences(), repository().preferences.first())
    }

    @Test
    fun writes_areReadBack() = runTest {
        val repo = repository()

        repo.setThemeMode(ThemeMode.DARK)
        repo.setAmoled(true)
        repo.setDynamicColor(false)

        assertEquals(
            UserPreferences(themeMode = ThemeMode.DARK, amoled = true, dynamicColor = false),
            repo.preferences.first(),
        )
    }

    @Test
    fun themeMode_lastWriteWins() = runTest {
        val repo = repository()

        repo.setThemeMode(ThemeMode.LIGHT)
        repo.setThemeMode(ThemeMode.SYSTEM)

        assertEquals(ThemeMode.SYSTEM, repo.preferences.first().themeMode)
    }
}
