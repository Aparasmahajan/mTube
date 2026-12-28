package com.utube.core.extractor.account

import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.model.PageToken
import com.utube.core.extractor.model.VideoPage
import com.utube.core.extractor.shorts.InnerTubeShorts
import javax.inject.Inject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * Signed-in YouTube data: **unofficial**. It replays what youtube.com does with a browser
 * session's cookies, which YouTube's terms don't allow for third-party apps, so it's strictly
 * opt-in. Implementations are main-safe and throw only [ExtractorException], with
 * [ExtractorException.SignedOut] once the cookies stop working.
 */
interface AccountExtractor {

    /** The Google accounts and brand channels the session can act as. */
    suspend fun identities(credentials: YouTubeCredentials): List<YouTubeIdentity>

    /** First page of the identity's personalized home feed (YouTube's own recommendations). */
    suspend fun homeFeed(credentials: YouTubeCredentials): VideoPage

    suspend fun homeFeedMore(credentials: YouTubeCredentials, page: PageToken): VideoPage

    /** The start of the identity's own Shorts feed. */
    suspend fun shortsFeed(credentials: YouTubeCredentials): VideoPage

    suspend fun shortsFeedMore(credentials: YouTubeCredentials, page: PageToken): VideoPage

    /** Every channel the identity subscribes to (the "All subscriptions" page), in YouTube's order. */
    suspend fun subscriptions(credentials: YouTubeCredentials): List<SubscribedChannel>
}

internal class InnerTubeAccountExtractor @Inject constructor(
    private val client: InnerTubeWebClient,
) : AccountExtractor {

    private val shorts = InnerTubeShorts(client)

    override suspend fun identities(credentials: YouTubeCredentials): List<YouTubeIdentity> {
        requireSignedIn(credentials)
        val json = client.post("account/accounts_list", credentials) {
            putJsonObject("accountReadMask") {
                put("returnOwner", true)
                put("returnBrandAccounts", true)
                put("returnPersonaAccounts", false)
            }
        }
        return parse { AccountParser.identities(json) }
    }

    override suspend fun homeFeed(credentials: YouTubeCredentials): VideoPage {
        requireSignedIn(credentials)
        val json = client.post("browse", credentials) { put("browseId", HOME_BROWSE_ID) }
        return parse { AccountParser.homeFeed(json) }
    }

    override suspend fun homeFeedMore(credentials: YouTubeCredentials, page: PageToken): VideoPage {
        val continuation = requireNotNull(page.value as? HomeContinuation) { "Not a home feed page token" }
        requireSignedIn(credentials)
        val json = client.post("browse", credentials) { put("continuation", continuation.token) }
        return parse { AccountParser.homeFeedContinuation(json) }
    }

    override suspend fun shortsFeed(credentials: YouTubeCredentials): VideoPage {
        requireSignedIn(credentials)
        return shorts.feed(seedVideoId = null, credentials)
    }

    override suspend fun shortsFeedMore(credentials: YouTubeCredentials, page: PageToken): VideoPage {
        requireSignedIn(credentials)
        return shorts.more(page, credentials)
    }

    override suspend fun subscriptions(credentials: YouTubeCredentials): List<SubscribedChannel> {
        requireSignedIn(credentials)
        val channels = mutableListOf<SubscribedChannel>()
        var page = parse { AccountParser.subscriptions(client.post("browse", credentials) { put("browseId", CHANNELS_BROWSE_ID) }) }
        var pages = 1
        while (true) {
            channels += page.channels
            val token = page.continuation ?: break
            // A guard against a continuation loop; 60 pages is several thousand channels.
            if (pages++ >= MAX_SUBSCRIPTION_PAGES) break
            page = parse { AccountParser.subscriptions(client.post("browse", credentials) { put("continuation", token) }) }
        }
        return channels.distinctBy { it.id }
    }

    private fun requireSignedIn(credentials: YouTubeCredentials) {
        if (!credentials.isSignedIn) throw ExtractorException.SignedOut("The saved cookies hold no YouTube sign-in")
    }

    private inline fun <T> parse(block: () -> T): T = try {
        block()
    } catch (e: ExtractorException) {
        throw e
    } catch (e: RuntimeException) {
        throw ExtractorException.ParsingFailed("Unexpected signed-in response: ${e.message}", e)
    }

    private companion object {
        const val HOME_BROWSE_ID = "FEwhat_to_watch"
        const val CHANNELS_BROWSE_ID = "FEchannels"
        const val MAX_SUBSCRIPTION_PAGES = 60
    }
}
