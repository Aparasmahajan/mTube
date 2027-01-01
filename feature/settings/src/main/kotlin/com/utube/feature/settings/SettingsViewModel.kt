package com.utube.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.utube.core.data.model.AudioQuality
import com.utube.core.data.model.FeedPreviews
import com.utube.core.data.model.SpeedRange
import com.utube.core.data.model.SponsorCategory
import com.utube.core.data.model.ThemeMode
import com.utube.core.data.model.UserPreferences
import com.utube.core.data.io.SubscriptionFiles
import com.utube.core.data.io.WatchHistoryFiles
import com.utube.core.data.model.AccountsState
import com.utube.core.data.repository.AccountRepository
import com.utube.core.data.repository.FeedMemoryRepository
import com.utube.core.data.repository.HistoryRepository
import com.utube.core.data.repository.SubscriptionRepository
import com.utube.core.data.repository.UserPreferencesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** One-off results of imports and exports, shown as a toast. */
sealed interface SettingsMessage {
    data class Imported(val added: Int, val total: Int) : SettingsMessage
    data class Exported(val count: Int) : SettingsMessage
    data object ImportFailed : SettingsMessage
    data object ExportFailed : SettingsMessage
    data class HistoryImported(val added: Int, val total: Int) : SettingsMessage
    data object HistoryImportFailed : SettingsMessage
    data class SubscriptionsSynced(val added: Int, val found: Int) : SettingsMessage
    data class SubscriptionsSyncFailed(val error: Throwable) : SettingsMessage
    data object RecommendationsReset : SettingsMessage
}

sealed interface SettingsUiState {
    data object Loading : SettingsUiState
    data class Ready(val preferences: UserPreferences) : SettingsUiState
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val preferencesRepository: UserPreferencesRepository,
    private val subscriptions: SubscriptionRepository,
    private val history: HistoryRepository,
    private val accountRepository: AccountRepository,
    private val feedMemory: FeedMemoryRepository,
) : ViewModel(), SettingsActions {

    private val _messages = MutableSharedFlow<SettingsMessage>(extraBufferCapacity = 1)
    val messages: SharedFlow<SettingsMessage> = _messages.asSharedFlow()

    val uiState: StateFlow<SettingsUiState> = preferencesRepository.preferences
        .map<UserPreferences, SettingsUiState> { SettingsUiState.Ready(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState.Loading)

    /** Signed-in YouTube profiles for the optional personal feed. */
    val accounts: StateFlow<AccountsState> = accountRepository.state
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AccountsState())

    override fun setThemeMode(mode: ThemeMode) = update { setThemeMode(mode) }

    override fun setAmoled(enabled: Boolean) = update { setAmoled(enabled) }

    override fun setDynamicColor(enabled: Boolean) = update { setDynamicColor(enabled) }

    override fun setBackgroundPlay(enabled: Boolean) = update { setBackgroundPlay(enabled) }

    override fun setPictureInPicture(enabled: Boolean) = update { setPictureInPicture(enabled) }

    override fun setSpeedRange(range: SpeedRange) = update { setSpeedRange(range) }
    override fun setDefaultSpeed(speed: Float) = update { setPlaybackSpeed(speed) }
    override fun setHoldSpeed(speed: Float) = update { setHoldSpeed(speed) }
    override fun setShortsSpeed(speed: Float) = update { setShortsSpeed(speed) }
    override fun setSeekStepSeconds(seconds: Int) = update { setSeekStepSeconds(seconds) }
    override fun setAudioQuality(wifi: Boolean, quality: AudioQuality) = update { setAudioQuality(wifi, quality) }
    override fun setNormalizeVolume(enabled: Boolean) = update { setNormalizeVolume(enabled) }
    override fun setCrossfade(seconds: Int) = update { setCrossfade(seconds) }
    override fun setSkipSilence(enabled: Boolean) = update { setSkipSilence(enabled) }
    override fun setOtherSources(enabled: Boolean) = update { setOtherSources(enabled) }
    override fun setJamendoClientId(id: String) = update { setJamendoClientId(id) }
    override fun setDownloadOnWifiOnly(enabled: Boolean) = update { setDownloadOnWifiOnly(enabled) }
    override fun setPlaylistsOnly(enabled: Boolean) = update { setPlaylistsOnly(enabled) }
    override fun setDownloadQuality(quality: AudioQuality) = update { setDownloadQuality(quality) }
    override fun setPipedFallback(enabled: Boolean) = update { setPipedFallback(enabled) }

    override fun setAutoplayNext(enabled: Boolean) = update { setAutoplayNext(enabled) }
    override fun setFeedPreviews(previews: FeedPreviews) = update { setFeedPreviews(previews) }
    override fun setAmbientMode(enabled: Boolean) = update { setAmbientMode(enabled) }

    override fun setFullscreenProgressLine(enabled: Boolean) = update { setFullscreenProgressLine(enabled) }

    override fun resetRecommendations() {
        viewModelScope.launch {
            feedMemory.reset()
            _messages.emit(SettingsMessage.RecommendationsReset)
        }
    }

    override fun setSponsorBlock(enabled: Boolean) = update { setSponsorBlock(enabled) }

    override fun setSponsorBlockCategory(category: SponsorCategory, enabled: Boolean) =
        update { setSponsorBlockCategory(category, enabled) }

    override fun setReturnDislike(enabled: Boolean) = update { setReturnDislike(enabled) }

    override fun setHistoryPaused(paused: Boolean) = update { setHistoryPaused(paused) }

    override fun selectProfile(profileKey: String?) {
        viewModelScope.launch { accountRepository.select(profileKey) }
    }

    override fun syncSubscriptions() {
        viewModelScope.launch {
            val message = try {
                val result = accountRepository.syncSubscriptions()
                SettingsMessage.SubscriptionsSynced(result.added, result.found)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SettingsMessage.SubscriptionsSyncFailed(e)
            }
            _messages.emit(message)
        }
    }

    override fun signOut(accountId: String) {
        viewModelScope.launch { accountRepository.signOut(accountId) }
    }

    /** Imports a Google Takeout watch-history.json or .html; [read] returns its text. */
    fun importHistory(read: suspend () -> String) {
        viewModelScope.launch {
            val watches = try {
                withContext(Dispatchers.Default) { WatchHistoryFiles.parse(withContext(Dispatchers.IO) { read() }) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.emit(SettingsMessage.HistoryImportFailed)
                return@launch
            }
            val added = history.import(watches)
            _messages.emit(SettingsMessage.HistoryImported(added, watches.size))
        }
    }

    /** Imports a Google Takeout CSV or NewPipe JSON file; [read] returns its text. */
    fun importSubscriptions(read: suspend () -> String) {
        viewModelScope.launch {
            val channels = try {
                SubscriptionFiles.parse(withContext(Dispatchers.IO) { read() })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.emit(SettingsMessage.ImportFailed)
                return@launch
            }
            val added = subscriptions.import(channels)
            _messages.emit(SettingsMessage.Imported(added, channels.size))
            // Fill the feed for the new channels; failures just leave it for the next refresh.
            runCatching { subscriptions.refreshFeed() }
        }
    }

    /** Writes subscriptions in NewPipe's JSON format through [write]. */
    fun exportSubscriptions(write: suspend (String) -> Unit) {
        viewModelScope.launch {
            val list = subscriptions.subscriptions.first()
            try {
                withContext(Dispatchers.IO) { write(SubscriptionFiles.exportNewPipe(list, EXPORT_APP_VERSION)) }
                _messages.emit(SettingsMessage.Exported(list.size))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.emit(SettingsMessage.ExportFailed)
            }
        }
    }

    private fun update(block: suspend UserPreferencesRepository.() -> Unit) {
        // Finished even when the page is left right after: the change was already shown as made.
        viewModelScope.launch { withContext(NonCancellable) { preferencesRepository.block() } }
    }
}

private const val EXPORT_APP_VERSION = "uTube"
