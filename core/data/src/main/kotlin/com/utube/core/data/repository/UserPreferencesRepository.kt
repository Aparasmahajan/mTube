package com.utube.core.data.repository

import com.utube.core.data.model.ThemeMode
import com.utube.core.data.model.UserPreferences
import kotlinx.coroutines.flow.Flow

interface UserPreferencesRepository {
    val preferences: Flow<UserPreferences>

    suspend fun setThemeMode(mode: ThemeMode)

    suspend fun setAmoled(enabled: Boolean)

    suspend fun setDynamicColor(enabled: Boolean)
}
