package com.utube.core.data.repository

import com.utube.core.data.account.AccountCodec
import com.utube.core.data.account.AccountStore
import com.utube.core.data.account.SecretBox
import com.utube.core.data.account.StoredAccounts
import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.account.AccountExtractor
import com.utube.core.extractor.account.YouTubeCredentials
import com.utube.core.extractor.account.YouTubeIdentity
import com.utube.core.extractor.model.PageToken
import com.utube.core.extractor.model.VideoPage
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
    }

    private val file get() = File(folder.root, "accounts.bin")
    private val extractor = FakeAccountExtractor()
    private fun repository() = DefaultAccountRepository(AccountStore(file, XorBox(), Dispatchers.Unconfined), extractor)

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
}
