package com.utube.feature.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utube.core.data.model.AccountsState
import com.utube.core.data.model.AudioQuality
import com.utube.core.data.model.FeedPreviews
import com.utube.core.data.model.MAX_CROSSFADE_SECONDS
import com.utube.core.data.model.SEEK_STEPS_SECONDS
import com.utube.core.data.model.SpeedRange
import com.utube.core.data.model.SponsorCategory
import com.utube.core.data.model.ThemeMode
import com.utube.core.data.model.UserPreferences
import com.utube.core.data.model.YouTubeProfile
import com.utube.core.ui.component.quietSliderColors
import com.utube.core.ui.format.speedLabel
import com.utube.core.ui.format.userMessage
import com.utube.core.ui.theme.UTubeTheme
import com.utube.core.ui.theme.supportsDynamicColor
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun SettingsScreen(
    /** Opens the YouTube sign-in screen; null hides the account section. */
    onSignIn: (() -> Unit)?,
    /** The music app: leaves out what only concerns videos. */
    isMusic: Boolean,
    modifier: Modifier = Modifier,
    /** Opens the music equalizer. */
    onEqualizer: (() -> Unit)? = null,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resolver = context.contentResolver

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            val res = context.resources
            val text = when (message) {
                is SettingsMessage.Imported -> res.getQuantityString(
                    R.plurals.feature_settings_imported, message.added, message.added, message.total,
                )
                is SettingsMessage.Exported -> res.getQuantityString(R.plurals.feature_settings_exported, message.count, message.count)
                SettingsMessage.ImportFailed -> res.getString(R.string.feature_settings_import_failed)
                SettingsMessage.ExportFailed -> res.getString(R.string.feature_settings_export_failed)
                is SettingsMessage.HistoryImported -> res.getQuantityString(
                    R.plurals.feature_settings_history_imported, message.added, message.added, message.total,
                )
                SettingsMessage.HistoryImportFailed -> res.getString(R.string.feature_settings_history_import_failed)
                is SettingsMessage.SubscriptionsSynced -> res.getQuantityString(
                    R.plurals.feature_settings_account_synced, message.found, message.added, message.found,
                )
                SettingsMessage.RecommendationsReset -> res.getString(R.string.feature_settings_recommendations_reset)
                is SettingsMessage.SubscriptionsSyncFailed ->
                    res.getString(R.string.feature_settings_account_sync_failed, message.error.userMessage(context))
            }
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        viewModel.importSubscriptions {
            checkNotNull(resolver.openInputStream(uri)) { "Cannot open $uri" }.bufferedReader().use { it.readText() }
        }
    }
    val historyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        viewModel.importHistory {
            checkNotNull(resolver.openInputStream(uri)) { "Cannot open $uri" }.bufferedReader().use { it.readText() }
        }
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        viewModel.exportSubscriptions { text ->
            checkNotNull(resolver.openOutputStream(uri, "wt")) { "Cannot open $uri" }.bufferedWriter().use { it.write(text) }
        }
    }

    when (val state = uiState) {
        SettingsUiState.Loading -> Unit
        is SettingsUiState.Ready -> SettingsContent(
            preferences = state.preferences,
            showDynamicColor = supportsDynamicColor,
            actions = viewModel,
            onImport = { importLauncher.launch(arrayOf("text/*", "application/json", "application/octet-stream")) },
            onExport = { exportLauncher.launch("subscriptions.json") },
            onImportHistory = { historyLauncher.launch(arrayOf("application/json", "text/html", "text/*", "application/octet-stream")) },
            accounts = accounts,
            onSignIn = onSignIn,
            isMusic = isMusic,
            onEqualizer = onEqualizer,
            modifier = modifier,
        )
    }
}

/** What the settings page can change; implemented by [SettingsViewModel]. */
internal interface SettingsActions {
    fun setThemeMode(mode: ThemeMode)
    fun setAmoled(enabled: Boolean)
    fun setDynamicColor(enabled: Boolean)
    fun setBackgroundPlay(enabled: Boolean)
    fun setPictureInPicture(enabled: Boolean)
    fun setSpeedRange(range: SpeedRange)
    fun setDefaultSpeed(speed: Float)
    fun setHoldSpeed(speed: Float)
    fun setShortsSpeed(speed: Float)
    fun setSeekStepSeconds(seconds: Int)
    fun setAudioQuality(wifi: Boolean, quality: AudioQuality)
    fun setNormalizeVolume(enabled: Boolean)
    fun setCrossfade(seconds: Int)
    fun setSkipSilence(enabled: Boolean)
    fun setOtherSources(enabled: Boolean)
    fun setJamendoClientId(id: String)
    fun setDownloadOnWifiOnly(enabled: Boolean)
    fun setPlaylistsOnly(enabled: Boolean)
    fun setDownloadQuality(quality: AudioQuality)
    fun setPipedFallback(enabled: Boolean)
    fun setAutoplayNext(enabled: Boolean)
    fun setFeedPreviews(previews: FeedPreviews)
    fun setAmbientMode(enabled: Boolean)
    fun setFullscreenProgressLine(enabled: Boolean)
    fun resetRecommendations()
    fun setSponsorBlock(enabled: Boolean)
    fun setSponsorBlockCategory(category: SponsorCategory, enabled: Boolean)
    fun setReturnDislike(enabled: Boolean)
    fun setHistoryPaused(paused: Boolean)
    fun selectProfile(profileKey: String?)
    fun syncSubscriptions()
    fun signOut(accountId: String)
}

@Composable
internal fun SettingsContent(
    preferences: UserPreferences,
    showDynamicColor: Boolean,
    actions: SettingsActions,
    modifier: Modifier = Modifier,
    onImport: () -> Unit = {},
    onExport: () -> Unit = {},
    onImportHistory: () -> Unit = {},
    accounts: AccountsState = AccountsState(),
    onSignIn: (() -> Unit)? = null,
    isMusic: Boolean = false,
    onEqualizer: (() -> Unit)? = null,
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
                        onClick = { actions.setThemeMode(mode) },
                    ),
                )
            }
        }

        SwitchRow(
            title = R.string.feature_settings_amoled,
            summary = R.string.feature_settings_amoled_summary,
            checked = preferences.amoled,
            onCheckedChange = actions::setAmoled,
            enabled = preferences.themeMode != ThemeMode.LIGHT,
        )

        if (showDynamicColor) {
            SwitchRow(
                title = R.string.feature_settings_dynamic_color,
                summary = R.string.feature_settings_dynamic_color_summary,
                checked = preferences.dynamicColor,
                onCheckedChange = actions::setDynamicColor,
            )
        }

        HorizontalDivider(Modifier.padding(top = 8.dp))
        SectionHeader(R.string.feature_settings_section_playback)
        if (isMusic) MusicPlayback(preferences, actions, onEqualizer) else VideoPlayback(preferences, actions)
        SwitchRow(
            title = R.string.feature_settings_piped_fallback,
            summary = R.string.feature_settings_piped_fallback_summary,
            checked = preferences.pipedFallback,
            onCheckedChange = actions::setPipedFallback,
        )

        if (isMusic) {
            HorizontalDivider(Modifier.padding(top = 8.dp))
            SectionHeader(R.string.feature_settings_section_library)
            SwitchRow(
                title = R.string.feature_settings_playlists_only,
                summary = R.string.feature_settings_playlists_only_summary,
                checked = preferences.playlistsOnly,
                onCheckedChange = actions::setPlaylistsOnly,
            )
            if (onSignIn != null) {
                HorizontalDivider(Modifier.padding(top = 8.dp))
                AccountSection(accounts, actions, onSignIn, isMusic = true)
            }
            HorizontalDivider(Modifier.padding(top = 8.dp))
            SectionHeader(R.string.feature_settings_section_music_history)
            SwitchRow(
                title = R.string.feature_settings_pause_music_history,
                summary = R.string.feature_settings_pause_music_history_summary,
                checked = preferences.historyPaused,
                onCheckedChange = actions::setHistoryPaused,
            )
            return@Column
        }

        HorizontalDivider(Modifier.padding(top = 8.dp))
        SectionHeader(R.string.feature_settings_section_sponsorblock)
        SwitchRow(
            title = R.string.feature_settings_sponsorblock,
            summary = R.string.feature_settings_sponsorblock_summary,
            checked = preferences.sponsorBlock,
            onCheckedChange = actions::setSponsorBlock,
        )
        SponsorCategory.entries.forEach { category ->
            val checked = category in preferences.sponsorBlockCategories
            ListItem(
                headlineContent = { Text(stringResource(category.labelRes)) },
                leadingContent = { Checkbox(checked = checked, onCheckedChange = null, enabled = preferences.sponsorBlock) },
                modifier = Modifier
                    .padding(start = 16.dp)
                    .toggleable(
                        value = checked,
                        enabled = preferences.sponsorBlock,
                        role = Role.Checkbox,
                        onValueChange = { actions.setSponsorBlockCategory(category, it) },
                    ),
            )
        }

        HorizontalDivider(Modifier.padding(top = 8.dp))
        SectionHeader(R.string.feature_settings_section_dislikes)
        SwitchRow(
            title = R.string.feature_settings_return_dislike,
            summary = R.string.feature_settings_return_dislike_summary,
            checked = preferences.returnDislike,
            onCheckedChange = actions::setReturnDislike,
        )

        if (onSignIn != null) {
            HorizontalDivider(Modifier.padding(top = 8.dp))
            AccountSection(accounts, actions, onSignIn, isMusic = false)
        }

        HorizontalDivider(Modifier.padding(top = 8.dp))
        SectionHeader(R.string.feature_settings_section_history)
        SwitchRow(
            title = R.string.feature_settings_pause_history,
            summary = R.string.feature_settings_pause_history_summary,
            checked = preferences.historyPaused,
            onCheckedChange = actions::setHistoryPaused,
        )
        ListItem(
            headlineContent = { Text(stringResource(R.string.feature_settings_reset_recommendations)) },
            supportingContent = { Text(stringResource(R.string.feature_settings_reset_recommendations_summary)) },
            modifier = Modifier.clickable(onClick = actions::resetRecommendations),
        )
        ListItem(
            headlineContent = { Text(stringResource(R.string.feature_settings_import_history)) },
            supportingContent = { Text(stringResource(R.string.feature_settings_import_history_summary)) },
            modifier = Modifier.clickable(onClick = onImportHistory),
        )
        ListItem(
            headlineContent = { Text(stringResource(R.string.feature_settings_import_subscriptions)) },
            supportingContent = { Text(stringResource(R.string.feature_settings_import_subscriptions_summary)) },
            modifier = Modifier.clickable(onClick = onImport),
        )
        ListItem(
            headlineContent = { Text(stringResource(R.string.feature_settings_export_subscriptions)) },
            supportingContent = { Text(stringResource(R.string.feature_settings_export_subscriptions_summary)) },
            modifier = Modifier.clickable(onClick = onExport),
        )
    }
}

@Composable
private fun VideoPlayback(preferences: UserPreferences, actions: SettingsActions) {
    SwitchRow(
        title = R.string.feature_settings_background_play,
        summary = R.string.feature_settings_background_play_summary,
        checked = preferences.backgroundPlay,
        onCheckedChange = actions::setBackgroundPlay,
    )
    SwitchRow(
        title = R.string.feature_settings_pip,
        summary = R.string.feature_settings_pip_summary,
        checked = preferences.pictureInPicture,
        onCheckedChange = actions::setPictureInPicture,
    )
    SwitchRow(
        title = R.string.feature_settings_autoplay,
        summary = R.string.feature_settings_autoplay_summary,
        checked = preferences.autoplayNext,
        onCheckedChange = actions::setAutoplayNext,
    )
    SwitchRow(
        title = R.string.feature_settings_ambient,
        summary = R.string.feature_settings_ambient_summary,
        checked = preferences.ambientMode,
        onCheckedChange = actions::setAmbientMode,
    )
    SwitchRow(
        title = R.string.feature_settings_progress_line,
        summary = R.string.feature_settings_progress_line_summary,
        checked = preferences.fullscreenProgressLine,
        onCheckedChange = actions::setFullscreenProgressLine,
    )
    FeedPreviewsRow(preferences.feedPreviews, actions::setFeedPreviews)
    SpeedSettings(preferences, actions)
    Text(
        text = stringResource(R.string.feature_settings_seek_step),
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.padding(start = 16.dp, top = 8.dp),
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(horizontal = 16.dp),
    ) {
        SEEK_STEPS_SECONDS.forEach { seconds ->
            FilterChip(
                selected = seconds == preferences.seekStepSeconds,
                onClick = { actions.setSeekStepSeconds(seconds) },
                label = { Text(stringResource(R.string.feature_settings_seek_step_seconds, seconds)) },
            )
        }
    }
}

/** The equalizer, crossfade, streaming and download quality, and volume. */
@Composable
private fun MusicPlayback(preferences: UserPreferences, actions: SettingsActions, onEqualizer: (() -> Unit)?) {
    if (onEqualizer != null) {
        ListItem(
            headlineContent = { Text(stringResource(R.string.feature_settings_equalizer)) },
            supportingContent = { Text(stringResource(R.string.feature_settings_equalizer_summary)) },
            modifier = Modifier.clickable(onClick = onEqualizer),
        )
    }
    CrossfadeRow(preferences.crossfadeSeconds, actions::setCrossfade)
    AudioQualityRow(R.string.feature_settings_audio_quality_wifi, preferences.audioQualityWifi) { actions.setAudioQuality(true, it) }
    AudioQualityRow(R.string.feature_settings_audio_quality_mobile, preferences.audioQualityMobile) { actions.setAudioQuality(false, it) }
    AudioQualityRow(R.string.feature_settings_audio_quality_downloads, preferences.downloadQuality, actions::setDownloadQuality)
    Text(
        text = stringResource(R.string.feature_settings_audio_quality_summary),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
    SwitchRow(
        title = R.string.feature_settings_other_sources,
        summary = R.string.feature_settings_other_sources_summary,
        checked = preferences.otherSources,
        onCheckedChange = actions::setOtherSources,
    )
    if (preferences.otherSources) JamendoRow(preferences.jamendoClientId, actions::setJamendoClientId)
    SwitchRow(
        title = R.string.feature_settings_normalize_volume,
        summary = R.string.feature_settings_normalize_volume_summary,
        checked = preferences.normalizeVolume,
        onCheckedChange = actions::setNormalizeVolume,
    )
    SwitchRow(
        title = R.string.feature_settings_skip_silence,
        summary = R.string.feature_settings_skip_silence_summary,
        checked = preferences.skipSilence,
        onCheckedChange = actions::setSkipSilence,
    )
    SwitchRow(
        title = R.string.feature_settings_download_wifi,
        summary = R.string.feature_settings_download_wifi_summary,
        checked = preferences.downloadOnWifiOnly,
        onCheckedChange = actions::setDownloadOnWifiOnly,
    )
}

/** Jamendo only answers apps with a key of their own, which everyone can get for free. */
@Composable
private fun JamendoRow(clientId: String, onChange: (String) -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    ListItem(
        headlineContent = { Text(stringResource(R.string.feature_settings_jamendo)) },
        supportingContent = { Text(clientId.ifBlank { stringResource(R.string.feature_settings_jamendo_summary) }) },
        modifier = Modifier.clickable { editing = true },
    )
    if (!editing) return
    var text by rememberSaveable { mutableStateOf(clientId) }
    AlertDialog(
        onDismissRequest = { editing = false },
        title = { Text(stringResource(R.string.feature_settings_jamendo)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.feature_settings_jamendo_how))
                OutlinedTextField(text, onValueChange = { text = it }, singleLine = true, label = { Text(stringResource(R.string.feature_settings_jamendo_label)) })
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onChange(text)
                editing = false
            }) { Text(stringResource(android.R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = { editing = false }) { Text(stringResource(android.R.string.cancel)) } },
    )
}

@Composable
private fun CrossfadeRow(seconds: Int, onChange: (Int) -> Unit) {
    // Saved when the finger lifts, by a callback the slider may have got long before: it reads the value then.
    var dragged by remember { mutableFloatStateOf(seconds.toFloat()) }
    LaunchedEffect(seconds) { dragged = seconds.toFloat() }
    val shown = dragged.roundToInt()
    val title = stringResource(R.string.feature_settings_crossfade)
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = {
            Column {
                Text(stringResource(R.string.feature_settings_crossfade_summary))
                Slider(
                    value = dragged,
                    onValueChange = { dragged = it },
                    onValueChangeFinished = { onChange(dragged.roundToInt()) },
                    valueRange = 0f..MAX_CROSSFADE_SECONDS.toFloat(),
                    steps = MAX_CROSSFADE_SECONDS - 1,
                    colors = quietSliderColors(),
                    modifier = Modifier.semantics { contentDescription = title },
                )
            }
        },
        trailingContent = {
            Text(if (shown == 0) stringResource(R.string.feature_settings_crossfade_off) else stringResource(R.string.feature_settings_crossfade_seconds, shown))
        },
    )
}

/**
 * The optional, unofficial YouTube sign-in: whose suggestions the home screen shows, signing
 * out, and adding an account behind a warning about what signing in means.
 */
@Composable
private fun AccountSection(accounts: AccountsState, actions: SettingsActions, onSignIn: () -> Unit, isMusic: Boolean) {
    var confirming by remember { mutableStateOf(false) }

    SectionHeader(R.string.feature_settings_section_account)
    Text(
        text = stringResource(if (isMusic) R.string.feature_settings_account_summary_music else R.string.feature_settings_account_summary),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
    if (accounts.profiles.isNotEmpty()) {
        Column(Modifier.selectableGroup()) {
            ProfileRow(
                title = stringResource(R.string.feature_settings_account_off),
                subtitle = stringResource(if (isMusic) R.string.feature_settings_account_off_summary_music else R.string.feature_settings_account_off_summary),
                selected = accounts.active == null,
                onClick = { actions.selectProfile(null) },
            )
            accounts.profiles.forEach { profile ->
                ProfileRow(
                    title = profile.name,
                    subtitle = profile.subtitle(),
                    selected = accounts.active?.key == profile.key,
                    onClick = { actions.selectProfile(profile.key) },
                )
            }
        }
        // The music app has no subscriptions to fill.
        accounts.active?.takeUnless { isMusic }?.let { active ->
            ListItem(
                headlineContent = { Text(stringResource(R.string.feature_settings_account_sync)) },
                supportingContent = { Text(stringResource(R.string.feature_settings_account_sync_summary, active.name)) },
                modifier = Modifier.clickable { actions.syncSubscriptions() },
            )
        }
        accounts.profiles.distinctBy { it.accountId }.forEach { profile ->
            ListItem(
                headlineContent = { Text(stringResource(R.string.feature_settings_account_sign_out)) },
                supportingContent = { Text(profile.email ?: profile.name) },
                modifier = Modifier.clickable { actions.signOut(profile.accountId) },
            )
        }
    }
    ListItem(
        headlineContent = {
            Text(stringResource(if (accounts.profiles.isEmpty()) R.string.feature_settings_account_sign_in else R.string.feature_settings_account_add))
        },
        modifier = Modifier.clickable { confirming = true },
    )

    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(stringResource(R.string.feature_settings_account_warning_title)) },
            text = { Text(stringResource(R.string.feature_settings_account_warning)) },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    onSignIn()
                }) { Text(stringResource(R.string.feature_settings_account_warning_continue)) }
            },
            dismissButton = {
                TextButton(onClick = { confirming = false }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }
}

/**
 * The speeds the player offers, as in YouTube Vanced: from, to and the step between (0.25× to
 * 2.5× in 0.25 steps by default), the default speed, the press-and-hold speed, and the one for Shorts.
 */
@Composable
private fun SpeedSettings(preferences: UserPreferences, actions: SettingsActions) {
    val range = preferences.speedRange
    ChipRow(R.string.feature_settings_speed_from, SpeedRange.MIN_CHOICES, range.min) { actions.setSpeedRange(range.copy(min = it)) }
    ChipRow(R.string.feature_settings_speed_to, SpeedRange.MAX_CHOICES, range.max) { actions.setSpeedRange(range.copy(max = it)) }
    ChipRow(R.string.feature_settings_speed_step, SpeedRange.STEP_CHOICES, range.step) { actions.setSpeedRange(range.copy(step = it)) }
    ChipRow(R.string.feature_settings_speed_default, range.values, range.snap(preferences.playbackSpeed), actions::setDefaultSpeed)
    ChipRow(R.string.feature_settings_speed_hold, SpeedRange.HOLD_CHOICES, preferences.holdSpeed, actions::setHoldSpeed)
    range.forShorts.let { shorts ->
        ChipRow(R.string.feature_settings_speed_shorts, shorts.values, shorts.snap(preferences.shortsSpeed), actions::setShortsSpeed)
    }
    if (range.max > MUTED_ABOVE) {
        Text(
            text = stringResource(R.string.feature_settings_speed_muted),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
}

/** A titled, sideways-scrolling row of speed chips. */
@Composable
private fun ChipRow(@StringRes title: Int, speeds: List<Float>, selected: Float, onSelect: (Float) -> Unit) {
    Text(
        text = stringResource(title),
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.padding(start = 16.dp, top = 8.dp),
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
    ) {
        speeds.forEach { speed ->
            FilterChip(
                selected = abs(speed - selected) < 0.001f,
                onClick = { onSelect(speed) },
                label = { Text(speedLabel(speed)) },
            )
        }
    }
}

/** The player mutes sound above this speed (ExoPlayer's time-stretcher limit). */
private const val MUTED_ABOVE = 8f

@Composable
private fun FeedPreviewsRow(selected: FeedPreviews, onSelect: (FeedPreviews) -> Unit) {
    Text(
        text = stringResource(R.string.feature_settings_feed_previews),
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.padding(start = 16.dp, top = 8.dp),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 16.dp)) {
        FeedPreviews.entries.forEach { previews ->
            FilterChip(
                selected = previews == selected,
                onClick = { onSelect(previews) },
                label = {
                    Text(
                        stringResource(
                            when (previews) {
                                FeedPreviews.ALWAYS -> R.string.feature_settings_feed_previews_always
                                FeedPreviews.WIFI -> R.string.feature_settings_feed_previews_wifi
                                FeedPreviews.OFF -> R.string.feature_settings_feed_previews_off
                            },
                        ),
                    )
                },
            )
        }
    }
    Text(
        text = stringResource(R.string.feature_settings_feed_previews_summary),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}

@Composable
private fun AudioQualityRow(@StringRes title: Int, selected: AudioQuality, onSelect: (AudioQuality) -> Unit) {
    Text(
        text = stringResource(title),
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.padding(start = 16.dp, top = 8.dp),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 16.dp)) {
        AudioQuality.entries.forEach { quality ->
            FilterChip(
                selected = quality == selected,
                onClick = { onSelect(quality) },
                label = {
                    Text(
                        stringResource(
                            when (quality) {
                                AudioQuality.MAX -> R.string.feature_settings_audio_quality_max
                                AudioQuality.NORMAL -> R.string.feature_settings_audio_quality_normal
                                AudioQuality.LOW -> R.string.feature_settings_audio_quality_low
                            },
                        ),
                    )
                },
            )
        }
    }
}

@Composable
private fun ProfileRow(title: String, subtitle: String?, selected: Boolean, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = if (subtitle != null) {
            { Text(subtitle) }
        } else {
            null
        },
        leadingContent = { RadioButton(selected = selected, onClick = null) },
        modifier = Modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
    )
}

private fun YouTubeProfile.subtitle(): String? = listOfNotNull(handle, email.takeIf { pageId == null }).joinToString(" · ").ifEmpty { null }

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

private val SponsorCategory.labelRes: Int
    @StringRes get() = when (this) {
        SponsorCategory.SPONSOR -> R.string.feature_settings_sb_sponsor
        SponsorCategory.SELF_PROMO -> R.string.feature_settings_sb_selfpromo
        SponsorCategory.INTERACTION -> R.string.feature_settings_sb_interaction
        SponsorCategory.INTRO -> R.string.feature_settings_sb_intro
        SponsorCategory.OUTRO -> R.string.feature_settings_sb_outro
        SponsorCategory.PREVIEW -> R.string.feature_settings_sb_preview
        SponsorCategory.MUSIC_OFFTOPIC -> R.string.feature_settings_sb_music_offtopic
        SponsorCategory.FILLER -> R.string.feature_settings_sb_filler
    }

private object PreviewActions : SettingsActions {
    override fun setThemeMode(mode: ThemeMode) = Unit
    override fun setAmoled(enabled: Boolean) = Unit
    override fun setDynamicColor(enabled: Boolean) = Unit
    override fun setBackgroundPlay(enabled: Boolean) = Unit
    override fun setPictureInPicture(enabled: Boolean) = Unit
    override fun setSpeedRange(range: SpeedRange) = Unit
    override fun setDefaultSpeed(speed: Float) = Unit
    override fun setHoldSpeed(speed: Float) = Unit
    override fun setShortsSpeed(speed: Float) = Unit
    override fun setSeekStepSeconds(seconds: Int) = Unit
    override fun setAudioQuality(wifi: Boolean, quality: AudioQuality) = Unit
    override fun setNormalizeVolume(enabled: Boolean) = Unit
    override fun setCrossfade(seconds: Int) = Unit
    override fun setSkipSilence(enabled: Boolean) = Unit
    override fun setOtherSources(enabled: Boolean) = Unit
    override fun setJamendoClientId(id: String) = Unit
    override fun setDownloadOnWifiOnly(enabled: Boolean) = Unit
    override fun setPlaylistsOnly(enabled: Boolean) = Unit
    override fun setDownloadQuality(quality: AudioQuality) = Unit
    override fun setPipedFallback(enabled: Boolean) = Unit
    override fun setAutoplayNext(enabled: Boolean) = Unit
    override fun setFeedPreviews(previews: FeedPreviews) = Unit
    override fun setAmbientMode(enabled: Boolean) = Unit
    override fun setFullscreenProgressLine(enabled: Boolean) = Unit
    override fun resetRecommendations() = Unit
    override fun setSponsorBlock(enabled: Boolean) = Unit
    override fun setSponsorBlockCategory(category: SponsorCategory, enabled: Boolean) = Unit
    override fun setReturnDislike(enabled: Boolean) = Unit
    override fun setHistoryPaused(paused: Boolean) = Unit
    override fun selectProfile(profileKey: String?) = Unit
    override fun syncSubscriptions() = Unit
    override fun signOut(accountId: String) = Unit
}

@Preview(showBackground = true)
@Composable
private fun SettingsContentPreview() {
    UTubeTheme(dynamicColor = false) {
        SettingsContent(
            preferences = UserPreferences(themeMode = ThemeMode.DARK, amoled = true),
            showDynamicColor = true,
            actions = PreviewActions,
        )
    }
}
