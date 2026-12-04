package com.utube.core.extractor.account

import com.utube.core.extractor.ExtractorException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The video cards (`lockupViewModel`) are real `WEB` responses captured 2026-12-03. The grid
 * around them, the other item kinds and the account list follow the signed-in layout but are
 * hand-written, since no account was available to capture from.
 */
class AccountParserTest {

    private fun fixture(name: String): JsonElement =
        Json.parseToJsonElement(checkNotNull(javaClass.getResourceAsStream("/account/$name.json")).bufferedReader().readText())

    @Test
    fun homeFeed_keepsVideosAndShortsAndDropsAdsAndMixes() {
        val page = AccountParser.homeFeed(fixture("home"))

        assertEquals(
            listOf("E8gmARGvPlI", "aqz-KE-bpKQ", "Xq3oe1Bg5Zs", "jfKfPfyJRdk", "09839DpTctU"),
            page.items.map { it.id },
        )
        assertEquals("4qmFsgKbARIPRkV3aGF0X3RvX3dhdGNo", (page.nextPage!!.value as HomeContinuation).token)
    }

    @Test
    fun lockup_readsTitleChannelDurationViewsAndAge() {
        val video = AccountParser.homeFeed(fixture("home")).items.first()

        assertEquals("Wham! - Last Christmas (Official Video)", video.title)
        assertEquals("WHAM!", video.channelName)
        assertEquals("UCT41vlFeZ_asAUCY7BOiJVQ", video.channelId)
        assertEquals(4 * 60 + 39L, video.durationSeconds)
        assertEquals(1_100_000_000L, video.viewCount)
        assertEquals("17 years ago", video.uploadedText)
        assertEquals(2, video.thumbnails.size)
        assertTrue(video.channelAvatars.isNotEmpty())
        assertTrue("official artist badge", video.isChannelVerified)
        assertFalse(video.isLive)
        assertFalse(video.isShort)
    }

    @Test
    fun videoRenderer_readsTheClassicLayout() {
        val items = AccountParser.homeFeed(fixture("home")).items
        val video = items.single { it.id == "aqz-KE-bpKQ" }
        val live = items.single { it.id == "jfKfPfyJRdk" }

        assertEquals("Big Buck Bunny 60fps 4K", video.title)
        assertEquals("Blender", video.channelName)
        assertEquals("UCSMOQeBJ2RAnuFungnQOxLg", video.channelId)
        assertEquals(635L, video.durationSeconds)
        assertEquals(15_307_148L, video.viewCount)
        assertEquals("10 years ago", video.uploadedText)
        assertTrue(video.isChannelVerified)
        assertEquals(1, video.channelAvatars.size)

        assertTrue(live.isLive)
        assertNull(live.durationSeconds)
        assertEquals(31_540L, live.viewCount)
    }

    @Test
    fun shortsShelf_itemsAreShorts() {
        val short = AccountParser.homeFeed(fixture("home")).items.single { it.isShort }

        assertEquals("Xq3oe1Bg5Zs", short.id)
        assertEquals("A short clip", short.title)
        assertEquals(2_400_000L, short.viewCount)
    }

    @Test
    fun continuation_appendsAndEndsWithoutToken() {
        val page = AccountParser.homeFeedContinuation(fixture("home2"))

        assertEquals(listOf("e5fZBWuEBPU"), page.items.map { it.id })
        assertNull(page.nextPage)
    }

    @Test
    fun responseWithoutGrid_failsToParse() {
        assertThrows(ExtractorException.ParsingFailed::class.java) {
            AccountParser.homeFeed(Json.parseToJsonElement("""{"contents":{}}"""))
        }
    }

    @Test
    fun signedOutHome_isDetected() {
        assertTrue(InnerTubeWebClient.isLoggedOut(fixture("home_logged_out")))
        assertFalse(InnerTubeWebClient.isLoggedOut(fixture("home")))
    }

    @Test
    fun identities_listAccountsAndBrandChannelsInAuthUserOrder() {
        val identities = AccountParser.identities(fixture("accounts_list"))

        assertEquals(listOf("Test User", "Test Brand", "Second"), identities.map { it.name })
        val (own, brand, second) = identities
        assertEquals("@testuser", own.handle)
        assertEquals("test.user@example.com", own.email)
        assertNull(own.pageId)
        assertTrue(own.isSelected)
        assertTrue(own.hasChannel)
        assertEquals(0, own.authUser)

        assertEquals("111222333444555666", brand.pageId)
        assertEquals(0, brand.authUser)
        assertFalse(brand.isSelected)

        assertEquals(1, second.authUser)
        assertEquals("second@example.com", second.email)
        assertNull(second.handle)
        assertFalse(second.hasChannel)
        assertEquals("https://yt3.ggpht.com/second=s88", second.avatars.single().url)
        assertNotNull(own.avatars.singleOrNull())
    }

    @Test
    fun counts_andDurations() {
        assertEquals(0L, parseCount("No views"))
        assertEquals(973_000_000L, parseCount("973M"))
        assertEquals(1_500L, parseCount("1.5K views"))
        assertEquals(42L, parseCount("42 views"))
        assertNull(parseCount("Premieres soon"))

        assertEquals(59L, parseDuration("0:59"))
        assertEquals(3_723L, parseDuration("1:02:03"))
        assertNull(parseDuration("LIVE"))
        assertNull(parseDuration("SHORTS"))
    }

    @Test
    fun subscriptions_readChannelsAndTheContinuation() {
        val first = AccountParser.subscriptions(fixture("channels"))

        assertEquals(listOf("UCsXVk37bltHxD1rDPwtNM8Q", "UCBJycsmduvYEL83R_U4JriQ"), first.channels.map { it.id })
        assertEquals("Kurzgesagt", first.channels.first().name)
        assertTrue(first.channels.first().avatars.first().url.startsWith("https://yt3.ggpht.com/"))
        assertEquals("4qmFsgIcEgpGRWNoYW5uZWxz", first.continuation)

        val last = AccountParser.subscriptions(fixture("channels2"))
        assertEquals(listOf("UCHnyfMqiRRG1u-2MsSQLbXA", "UCsXVk37bltHxD1rDPwtNM8Q"), last.channels.map { it.id })
        assertNull(last.continuation)
    }
}
