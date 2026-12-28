package com.utube.feature.settings

import com.utube.core.data.model.AudioQuality
import com.utube.core.data.model.SpeedRange
import com.utube.core.data.model.SponsorCategory
import com.utube.core.data.model.SubscriptionSync
import com.utube.core.extractor.ExtractorException
import com.utube.core.data.model.ThemeMode
import com.utube.core.data.model.UserPreferences
import com.utube.core.testing.FakeAccountRepository
import com.utube.core.testing.FakeFeedMemoryRepository
import com.utube.core.testing.FakeHistoryRepository
import com.utube.core.testing.FakeSubscriptionRepository
import com.utube.core.testing.testProfile
import com.utube.core.testing.FakeUserPreferencesRepository
import com.utube.core.testing.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repository = FakeUserPreferencesRepository()
    private val subscriptions = FakeSubscriptionRepository()
    private val history = FakeHistoryRepository()
    private val accounts = FakeAccountRepository()

    private fun viewModel() = SettingsViewModel(repository, subscriptions, history, accounts, FakeFeedMemoryRepository())

    @Test
    fun uiState_isLoadingUntilCollected() {
        assertEquals(SettingsUiState.Loading, viewModel().uiState.value)
    }

    @Test
    fun uiState_reflectsRepository() = runTest {
        val viewModel = viewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        assertEquals(SettingsUiState.Ready(UserPreferences()), viewModel.uiState.value)
    }

    @Test
    fun actions_updateRepositoryAndState() = runTest {
        val viewModel = viewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        viewModel.setThemeMode(ThemeMode.DARK)
        viewModel.setAmoled(true)
        viewModel.setDynamicColor(true)

        val expected = UserPreferences(themeMode = ThemeMode.DARK, amoled = true, dynamicColor = true)
        assertEquals(expected, repository.preferences.value)
        assertEquals(SettingsUiState.Ready(expected), viewModel.uiState.value)
    }

    @Test
    fun playbackAndIntegrationSettings_areSaved() = runTest {
        val viewModel = viewModel()

        viewModel.setBackgroundPlay(false)
        viewModel.setPictureInPicture(false)
        viewModel.setSponsorBlock(false)
        viewModel.setSponsorBlockCategory(SponsorCategory.INTRO, true)
        viewModel.setSponsorBlockCategory(SponsorCategory.SPONSOR, false)
        viewModel.setReturnDislike(false)
        viewModel.setSpeedRange(SpeedRange(min = 0.5f, max = 3f, step = 0.5f))
        viewModel.setDefaultSpeed(1.5f)
        viewModel.setHoldSpeed(3f)
        viewModel.setShortsSpeed(2f)
        viewModel.setSeekStepSeconds(30)
        viewModel.setAudioQuality(wifi = false, quality = AudioQuality.LOW)
        viewModel.setNormalizeVolume(false)

        val prefs = repository.preferences.value
        assertEquals(SpeedRange(0.5f, 3f, 0.5f), prefs.speedRange)
        assertEquals(1.5f, prefs.playbackSpeed)
        assertEquals(3f, prefs.holdSpeed)
        assertEquals(2f, prefs.shortsSpeed)
        assertEquals(30, prefs.seekStepSeconds)
        assertEquals(AudioQuality.LOW, prefs.audioQualityMobile)
        assertEquals(AudioQuality.MAX, prefs.audioQualityWifi)
        assertEquals(false, prefs.normalizeVolume)
        assertEquals(false, prefs.backgroundPlay)
        assertEquals(false, prefs.pictureInPicture)
        assertEquals(false, prefs.sponsorBlock)
        assertEquals(setOf(SponsorCategory.SELF_PROMO, SponsorCategory.INTERACTION, SponsorCategory.INTRO), prefs.sponsorBlockCategories)
        assertEquals(false, prefs.returnDislike)
    }

    @Test
    fun importSubscriptions_addsChannelsAndRefreshesTheFeed() = runTest {
        val viewModel = viewModel()
        val message = async(start = CoroutineStart.UNDISPATCHED) { viewModel.messages.first() }
        val id = "UC" + "a".repeat(22)
        val csv = "Channel Id,Channel Url,Channel Title\n$id,http://www.youtube.com/channel/$id,Alpha\n"

        viewModel.importSubscriptions { csv }

        assertEquals(SettingsMessage.Imported(1, 1), message.await())
        assertEquals(listOf("Alpha"), subscriptions.subscriptions.value.map { it.name })
    }

    @Test
    fun importSubscriptions_reportsUnknownFiles() = runTest {
        val viewModel = viewModel()
        val message = async(start = CoroutineStart.UNDISPATCHED) { viewModel.messages.first() }

        viewModel.importSubscriptions { "not a subscriptions file" }

        assertEquals(SettingsMessage.ImportFailed, message.await())
        assertEquals(0, subscriptions.refreshes)
    }

    @Test
    fun importHistory_addsTakeoutEntries() = runTest {
        val viewModel = viewModel()
        val message = async(start = CoroutineStart.UNDISPATCHED) { viewModel.messages.first() }
        val json = """[{"header":"YouTube","title":"Watched One","titleUrl":"https://www.youtube.com/watch?v=aaaaaaaaaaa","time":"2026-11-30T10:00:00Z"},
            {"header":"YouTube","title":"Watched Two","titleUrl":"https://www.youtube.com/watch?v=bbbbbbbbbbb","time":"2026-11-29T10:00:00Z"}]"""

        viewModel.importHistory { json }

        assertEquals(SettingsMessage.HistoryImported(2, 2), message.await())
        assertEquals(listOf("aaaaaaaaaaa", "bbbbbbbbbbb"), history.imported.map { it.videoId })
    }

    @Test
    fun importHistory_reportsUnknownFiles() = runTest {
        val viewModel = viewModel()
        val message = async(start = CoroutineStart.UNDISPATCHED) { viewModel.messages.first() }

        viewModel.importHistory { "Channel Id,Channel Url" }

        assertEquals(SettingsMessage.HistoryImportFailed, message.await())
    }

    @Test
    fun accounts_canBeSwitchedTurnedOffAndSignedOut() = runTest {
        val viewModel = viewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.accounts.collect {} }
        val me = testProfile("Me")
        val brand = testProfile("Brand", pageId = "42")
        accounts.state.value = com.utube.core.data.model.AccountsState(listOf(me, brand), me)

        viewModel.selectProfile(brand.key)
        assertEquals(brand, viewModel.accounts.value.active)

        viewModel.selectProfile(null)
        assertEquals(null, viewModel.accounts.value.active)

        viewModel.signOut(me.accountId)
        assertEquals(emptyList<Any>(), viewModel.accounts.value.profiles)
    }

    @Test
    fun syncSubscriptions_reportsTheResult() = runTest {
        accounts.syncAnswer = SubscriptionSync(found = 40, added = 12)
        val viewModel = viewModel()
        val message = async(start = CoroutineStart.UNDISPATCHED) { viewModel.messages.first() }

        viewModel.syncSubscriptions()

        assertEquals(SettingsMessage.SubscriptionsSynced(added = 12, found = 40), message.await())
        assertEquals(1, accounts.syncCalls)
    }

    @Test
    fun syncSubscriptions_reportsFailures() = runTest {
        accounts.syncAnswer = ExtractorException.SignedOut()
        val viewModel = viewModel()
        val message = async(start = CoroutineStart.UNDISPATCHED) { viewModel.messages.first() }

        viewModel.syncSubscriptions()

        val failure = message.await() as SettingsMessage.SubscriptionsSyncFailed
        assertTrue(failure.error is ExtractorException.SignedOut)
    }
}
