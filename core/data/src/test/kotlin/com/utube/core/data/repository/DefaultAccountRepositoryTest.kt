package com.utube.core.data.repository

import com.utube.core.data.account.AccountCodec
import com.utube.core.data.account.AccountStore
import com.utube.core.data.account.SecretBox
import com.utube.core.data.account.StoredAccounts
import com.utube.core.data.model.SubscriptionSync
import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.account.AccountExtractor
import com.utube.core.extractor.account.SubscribedChannel
import com.utube.core.extractor.account.YouTubeCredentials
import com.utube.core.extractor.account.YouTubeIdentity
import com.utube.core.extractor.model.PageToken
import com.utube.core.extractor.model.Thumbnail
import com.utube.core.extractor.model.VideoPage
import com.utube.core.testing.FakeSubscriptionRepository
import com.utube.core.testing.testVideoSummary
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DefaultAccountRepositoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val cookies = "SID=sid; SAPISID=secret-apisid; HSID=h"

    /** Reversible stand-in for the Keystore box, so the file is still not plain text. */
    private class XorBox : SecretBox {
        override fun seal(plain: ByteArray) = byteArrayOf(7) + plain.map { (it.toInt() xor 0x5A).toByte() }
        override fun open(sealed: ByteArray): ByteArray {
            require(sealed.firstOrNull() == 7.toByte())
            return sealed.drop(1).map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
        }
    }

    private class FakeAccountExtractor : AccountExtractor {
        var identities: Any = listOf(identity("Me", selected = true), identity("Brand", pageId = "42"))
        val feedCredentials = mutableListOf<YouTubeCredentials>()

        override suspend fun identities(credentials: YouTubeCredentials): List<YouTubeIdentity> {
            val result = identities
            if (result is Throwable) throw result
            @Suppress("UNCHECKED_CAST")
            return result as List<YouTubeIdentity>
        }

        override suspend fun homeFeed(credentials: YouTubeCredentials): VideoPage {
            feedCredentials += credentials
            return VideoPage(listOf(testVideoSummary("aaaaaaaaaaa")), null)
        }

        override suspend fun homeFeedMore(credentials: YouTubeCredentials, page: PageToken) = homeFeed(credentials)

        override suspend fun shortsFeed(credentials: YouTubeCredentials) = homeFeed(credentials)

        override suspend fun shortsFeedMore(credentials: YouTubeCredentials, page: PageToken) = homeFeed(credentials)

        var channels = listOf(
            SubscribedChannel("UCaaaaaaaaaaaaaaaaaaaaaa", "Alpha", listOf(Thumbnail("https://yt3/a88", 88, 88), Thumbnail("https://yt3/a900", 900, 900))),
            SubscribedChannel("UCbbbbbbbbbbbbbbbbbbbbbb", "Beta", emptyList()),
        )
        val subscriptionCredentials = mutableListOf<YouTubeCredentials>()

        override suspend fun subscriptions(credentials: YouTubeCredentials): List<SubscribedChannel> {
            subscriptionCredentials += credentials
            return channels
        }
    }

    private val file get() = File(folder.root, "accounts.bin")
    private val extractor = FakeAccountExtractor()
    private val subscriptions = FakeSubscriptionRepository()
    private fun repository() = DefaultAccountRepository(AccountStore(file, XorBox(), Dispatchers.Unconfined), extractor, subscriptions)

    @Test
    fun signIn_savesProfilesAndActivatesTheSelectedIdentity() = runTest {
        val repository = repository()

        val profiles = repository.signIn(" $cookies ")

        assertEquals(listOf("Me", "Brand"), profiles.map { it.name })
        val state = repository.state.first()
        assertEquals("Me", state.active?.name)
        assertEquals(2, state.profiles.size)
        assertFalse("cookies aren't stored as plain text", file.readText().contains("secret-apisid"))

        // A new instance (app restart) reads the same state back.
        assertEquals(state, repository().state.first())
    }

    @Test
    fun personalFeed_usesTheActiveProfilesIdentity() = runTest {
        val repository = repository()
        val brand = repository.signIn(cookies).single { it.name == "Brand" }

        repository.select(brand.key)
        repository.personalFeed()

        val credentials = extractor.feedCredentials.single()
        assertEquals(cookies, credentials.cookies)
        assertEquals("42", credentials.pageId)
    }

    @Test
    fun music_isAskedAsTheActiveProfile_orAVisitor() = runTest {
        val repository = repository()
        assertNull(repository.credentials())

        val brand = repository.signIn(cookies).single { it.name == "Brand" }
        repository.select(brand.key)
        assertEquals("42", repository.credentials()?.pageId)

        repository.select(null)
        assertNull(repository.credentials())
        repository.select(brand.key)
        repository.signOut(brand.accountId)
        assertNull(repository.credentials())
    }

    @Test
    fun noActiveProfile_personalFeedThrowsSignedOut() = runTest {
        val repository = repository()
        repository.signIn(cookies)
        repository.select(null)

        assertTrue(runCatching { repository.personalFeed() }.exceptionOrNull() is ExtractorException.SignedOut)
        assertNull(repository.state.first().active)
    }

    @Test
    fun signingInAgain_replacesTheSameGoogleAccount() = runTest {
        val repository = repository()
        val first = repository.signIn(cookies)

        val second = repository.signIn("SAPISID=new")

        assertEquals(first.first().accountId, second.first().accountId)
        assertEquals(2, repository.state.first().profiles.size)
    }

    @Test
    fun signOut_removesTheAccountAndDeletesTheFile() = runTest {
        val repository = repository()
        val accountId = repository.signIn(cookies).first().accountId

        repository.signOut(accountId)

        assertEquals(com.utube.core.data.model.AccountsState(), repository.state.first())
        assertFalse(file.exists())
    }

    @Test
    fun cookiesWithoutSignIn_areRejected() = runTest {
        val error = runCatching { repository().signIn("PREF=1") }.exceptionOrNull()

        assertTrue(error is ExtractorException.SignedOut)
        assertFalse(file.exists())
    }

    @Test
    fun unreadableAccountList_fallsBackToOneProfile() = runTest {
        extractor.identities = ExtractorException.ParsingFailed("changed")

        val profiles = repository().signIn(cookies)

        assertEquals(1, profiles.size)
        assertEquals(0, profiles.single().authUser)
    }

    @Test
    fun corruptFile_readsAsEmptyAndIsRemoved() = runTest {
        file.writeBytes(byteArrayOf(1, 2, 3))

        assertEquals(com.utube.core.data.model.AccountsState(), repository().state.first())
        assertFalse(file.exists())
    }

    @Test
    fun codec_roundTrips() {
        val accounts = StoredAccounts(
            listOf(
                com.utube.core.data.account.StoredAccount(
                    "id", cookies,
                    listOf(com.utube.core.data.model.YouTubeProfile("id/0/", "id", "Me", "@me", "me@example.com", "https://a/b", 0, null)),
                ),
            ),
            "id/0/",
        )

        assertEquals(accounts, AccountCodec.decode(AccountCodec.encode(accounts)))
        assertTrue("toString hides cookies", "secret-apisid" !in accounts.toString())
        assertArrayEquals(byteArrayOf(1), XorBox().open(XorBox().seal(byteArrayOf(1))))
    }

    private companion object {
        fun identity(name: String, pageId: String? = null, selected: Boolean = false) = YouTubeIdentity(
            name = name, handle = "@$name", email = "me@example.com", avatars = emptyList(), authUser = 0,
            pageId = pageId, hasChannel = true, isSelected = selected,
        )
    }

    @Test
    fun syncSubscriptions_addsTheActiveProfilesChannels_andRefreshesTheFeed() = runTest {
        val repository = repository()
        repository.signIn(cookies)
        subscriptions.import(listOf(ChannelToFollow("UCbbbbbbbbbbbbbbbbbbbbbb", "Beta")))

        val result = repository.syncSubscriptions()

        assertEquals(SubscriptionSync(found = 2, added = 1), result)
        val alpha = subscriptions.subscriptions.value.first { it.channelId == "UCaaaaaaaaaaaaaaaaaaaaaa" }
        assertEquals("a small avatar is kept, not the 900px one", "https://yt3/a88", alpha.avatarUrl)
        assertEquals(1, subscriptions.refreshes)
        assertEquals(0, extractor.subscriptionCredentials.single().authUser)
    }

    @Test
    fun syncIfDue_runsOncePerProfile() = runTest {
        val repository = repository()
        assertNull("nothing to sync while signed out", repository.syncSubscriptionsIfDue())

        val profiles = repository.signIn(cookies)
        assertEquals(2, repository.syncSubscriptionsIfDue()?.found)
        assertNull(repository.syncSubscriptionsIfDue())

        repository.select(profiles[1].key)
        repository.syncSubscriptionsIfDue()
        assertEquals("42", extractor.subscriptionCredentials.last().pageId)
        assertEquals(2, extractor.subscriptionCredentials.size)
    }

    @Test
    fun syncWithoutAnActiveProfile_saysSignedOut() = runTest {
        try {
            repository().syncSubscriptions()
            org.junit.Assert.fail("expected SignedOut")
        } catch (expected: ExtractorException.SignedOut) {
            // nothing to sync
        }
    }
}
