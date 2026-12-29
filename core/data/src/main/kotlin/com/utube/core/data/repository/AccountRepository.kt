package com.utube.core.data.repository

import com.utube.core.data.account.AccountStore
import com.utube.core.data.account.StoredAccount
import com.utube.core.data.account.StoredAccounts
import com.utube.core.data.model.AccountsState
import com.utube.core.data.model.SubscriptionSync
import com.utube.core.data.model.YouTubeProfile
import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.account.AccountExtractor
import com.utube.core.extractor.account.YouTubeCredentials
import com.utube.core.extractor.account.YouTubeIdentity
import com.utube.core.extractor.model.PageToken
import com.utube.core.extractor.model.VideoPage
import com.utube.core.extractor.music.MusicAccount
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Optional, **unofficial** YouTube sign-in for the personal home feed, or in the music app for the
 * profile's own YouTube Music suggestions ([MusicAccount]). A sign-in is a browser
 * session's cookies (captured by the sign-in screen), kept encrypted on the device; one sign-in
 * can hold several Google accounts and brand channels, each a [YouTubeProfile].
 *
 * Nothing else in the app depends on an account: with none, everything works as before.
 */
interface AccountRepository {
    val state: Flow<AccountsState>

    /**
     * Saves a sign-in from the `youtube.com` cookie header and makes its current identity active.
     * Signing in again to the same Google account replaces the old cookies.
     */
    suspend fun signIn(cookies: String): List<YouTubeProfile>

    /** Switches the personal feed to [profileKey], or turns personal feeds off with null. */
    suspend fun select(profileKey: String?)

    /** Forgets a sign-in and all its profiles. */
    suspend fun signOut(accountId: String)

    /** The active profile's YouTube home feed. Throws [ExtractorException.SignedOut] when none is active. */
    suspend fun personalFeed(): VideoPage

    suspend fun personalFeedMore(page: PageToken): VideoPage

    /** The active profile's own Shorts feed, or its next page after [page]. */
    suspend fun personalShorts(page: PageToken? = null): VideoPage

    /**
     * Copies the active profile's YouTube subscriptions into the app's subscription list (adding,
     * never removing), then refreshes the feed if anything was added. Throws
     * [ExtractorException.SignedOut] when no profile is active.
     */
    suspend fun syncSubscriptions(): SubscriptionSync

    /** [syncSubscriptions], once per app run for each profile; null when skipped or none is active. */
    suspend fun syncSubscriptionsIfDue(): SubscriptionSync?
}

@Singleton
internal class DefaultAccountRepository @Inject constructor(
    private val store: AccountStore,
    private val extractor: AccountExtractor,
    private val subscriptions: SubscriptionRepository,
) : AccountRepository, MusicAccount {

    private val lock = Mutex()
    private val stored = MutableStateFlow<StoredAccounts?>(null)

    private val syncLock = Mutex()
    /** Profiles whose subscriptions were synced since the app started. */
    private val syncedProfiles = mutableSetOf<String>()

    override val state: Flow<AccountsState> = flow {
        loaded()
        emitAll(stored.filterNotNull().map { it.toState() })
    }

    override suspend fun signIn(cookies: String): List<YouTubeProfile> {
        val credentials = YouTubeCredentials(cookies.trim())
        if (!credentials.isSignedIn) throw ExtractorException.SignedOut("No YouTube sign-in in the captured cookies")
        val identities = try {
            extractor.identities(credentials)
        } catch (e: ExtractorException.ParsingFailed) {
            emptyList() // the switcher's layout changed; the feed itself may still work
        }.ifEmpty { listOf(fallbackIdentity()) }
        return update { current ->
            // Same Google account signed in again: keep its id so nothing else changes.
            val emails = identities.mapNotNull { it.email }.toSet()
            val previous = current.accounts.firstOrNull { account -> account.profiles.any { it.email != null && it.email in emails } }
            val id = previous?.id ?: UUID.randomUUID().toString()
            val profiles = identities.map { it.toProfile(id) }
            val account = StoredAccount(id, credentials.cookies, profiles)
            val accounts = current.accounts.filterNot { it.id == id } + account
            val active = identities.indexOfFirst { it.isSelected }.takeIf { it >= 0 } ?: 0
            StoredAccounts(accounts, profiles[active].key) to profiles
        }
    }

    override suspend fun select(profileKey: String?) {
        update { current ->
            require(profileKey == null || current.accounts.any { account -> account.profiles.any { it.key == profileKey } }) {
                "Unknown profile"
            }
            current.copy(activeKey = profileKey) to Unit
        }
    }

    override suspend fun signOut(accountId: String) {
        update { current ->
            val accounts = current.accounts.filterNot { it.id == accountId }
            val activeKey = current.activeKey?.takeIf { key -> accounts.any { account -> account.profiles.any { it.key == key } } }
            StoredAccounts(accounts, activeKey) to Unit
        }
    }

    override suspend fun personalFeed(): VideoPage = extractor.homeFeed(activeCredentials())

    override suspend fun personalFeedMore(page: PageToken): VideoPage = extractor.homeFeedMore(activeCredentials(), page)

    override suspend fun personalShorts(page: PageToken?): VideoPage =
        if (page == null) extractor.shortsFeed(activeCredentials()) else extractor.shortsFeedMore(activeCredentials(), page)

    override suspend fun syncSubscriptions(): SubscriptionSync = syncLock.withLock { sync() }

    override suspend fun syncSubscriptionsIfDue(): SubscriptionSync? = syncLock.withLock {
        val key = loaded().activeKey ?: return@withLock null
        if (key in syncedProfiles) null else sync()
    }

    private suspend fun sync(): SubscriptionSync {
        val key = loaded().activeKey ?: throw ExtractorException.SignedOut("No YouTube account is active")
        val channels = extractor.subscriptions(activeCredentials())
        val added = subscriptions.import(
            channels.map { channel ->
                val avatar = channel.avatars.filter { it.width in 1..AVATAR_MAX_WIDTH }.maxByOrNull { it.width } ?: channel.avatars.firstOrNull()
                ChannelToFollow(channel.id, channel.name, avatar?.url)
            },
        )
        syncedProfiles += key
        if (added > 0) {
            try {
                subscriptions.refreshFeed()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The channels are saved; the Subscriptions tab refreshes the feed itself.
            }
        }
        return SubscriptionSync(found = channels.size, added = added)
    }

    override suspend fun credentials(): YouTubeCredentials? {
        val current = loaded()
        val key = current.activeKey ?: return null
        return current.accounts.firstNotNullOfOrNull { account ->
            account.profiles.firstOrNull { it.key == key }?.let { YouTubeCredentials(account.cookies, it.authUser, it.pageId) }
        }
    }

    private suspend fun activeCredentials(): YouTubeCredentials =
        credentials() ?: throw ExtractorException.SignedOut("No YouTube account is active")

    private suspend fun loaded(): StoredAccounts = stored.value ?: lock.withLock {
        stored.value ?: store.read().also { stored.value = it }
    }

    private suspend fun <T> update(transform: (StoredAccounts) -> Pair<StoredAccounts, T>): T {
        loaded()
        return lock.withLock {
            val (next, result) = transform(checkNotNull(stored.value))
            store.write(next)
            stored.value = next
            result
        }
    }

    private fun StoredAccounts.toState(): AccountsState {
        val profiles = accounts.flatMap { it.profiles }
        return AccountsState(profiles, profiles.firstOrNull { it.key == activeKey })
    }

    private fun YouTubeIdentity.toProfile(accountId: String) = YouTubeProfile(
        key = "$accountId/$authUser/${pageId.orEmpty()}",
        accountId = accountId,
        name = name,
        handle = handle,
        email = email,
        avatarUrl = avatars.maxByOrNull { it.width }?.url,
        authUser = authUser,
        pageId = pageId,
    )

    private companion object {
        const val AVATAR_MAX_WIDTH = 300
    }

    /** When YouTube's account list can't be read, the sign-in still works as its first account. */
    private fun fallbackIdentity() = YouTubeIdentity(
        name = "YouTube account",
        handle = null,
        email = null,
        avatars = emptyList(),
        authUser = 0,
        pageId = null,
        hasChannel = false,
        isSelected = true,
    )
}
