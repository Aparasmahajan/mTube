package com.utube.feature.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utube.core.data.model.ThemeMode
import com.utube.core.data.model.UserPreferences
import com.utube.core.ui.theme.UTubeTheme
import com.utube.core.ui.theme.supportsDynamicColor

@Composable
internal fun SettingsScreen(
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    when (val state = uiState) {
        SettingsUiState.Loading -> Unit
        is SettingsUiState.Ready -> SettingsContent(
            preferences = state.preferences,
            showDynamicColor = supportsDynamicColor,
            onThemeModeChange = viewModel::setThemeMode,
            onAmoledChange = viewModel::setAmoled,
            onDynamicColorChange = viewModel::setDynamicColor,
            modifier = modifier,
        )
    }
}

@Composable
internal fun SettingsContent(
    preferences: UserPreferences,
    showDynamicColor: Boolean,
    onThemeModeChange: (ThemeMode) -> Unit,
    onAmoledChange: (Boolean) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        SectionHeader(R.string.feature_settings_section_appearance)

        Text(
            text = stringResource(R.string.feature_settings_theme),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(start = 16.dp, top = 8.dp),
        )
        Column(Modifier.selectableGroup()) {
            ThemeMode.entries.forEach { mode ->
                ListItem(
                    headlineContent = { Text(stringResource(mode.labelRes)) },
                    leadingContent = { RadioButton(selected = mode == preferences.themeMode, onClick = null) },
                    modifier = Modifier.selectable(
                        selected = mode == preferences.themeMode,
                        role = Role.RadioButton,
                        onClick = { onThemeModeChange(mode) },
                    ),
                )
            }
        }

        SwitchRow(
            title = R.string.feature_settings_amoled,
            summary = R.string.feature_settings_amoled_summary,
            checked = preferences.amoled,
            onCheckedChange = onAmoledChange,
            enabled = preferences.themeMode != ThemeMode.LIGHT,
        )

        if (showDynamicColor) {
            SwitchRow(
                title = R.string.feature_settings_dynamic_color,
                summary = R.string.feature_settings_dynamic_color_summary,
                checked = preferences.dynamicColor,
                onCheckedChange = onDynamicColorChange,
            )
        }
    }
}

@Composable
private fun SectionHeader(@StringRes title: Int) {
    Text(
        text = stringResource(title),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun SwitchRow(
    @StringRes title: Int,
    @StringRes summary: Int,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    ListItem(
        headlineContent = { Text(stringResource(title)) },
        supportingContent = { Text(stringResource(summary)) },
        trailingContent = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
        modifier = Modifier.toggleable(
            value = checked,
            enabled = enabled,
            role = Role.Switch,
            onValueChange = onCheckedChange,
        ),
    )
}

private val ThemeMode.labelRes: Int
    @StringRes get() = when (this) {
        ThemeMode.SYSTEM -> R.string.feature_settings_theme_system
        ThemeMode.LIGHT -> R.string.feature_settings_theme_light
        ThemeMode.DARK -> R.string.feature_settings_theme_dark
    }

@Preview(showBackground = true)
@Composable
private fun SettingsContentPreview() {
    UTubeTheme(dynamicColor = false) {
        SettingsContent(
            preferences = UserPreferences(themeMode = ThemeMode.DARK, amoled = true),
            showDynamicColor = true,
            onThemeModeChange = {},
            onAmoledChange = {},
            onDynamicColorChange = {},
        )
    }
}
