package com.utube.core.testing

import com.utube.core.data.model.AccountsState
import com.utube.core.data.model.SubscriptionSync
import com.utube.core.data.model.YouTubeProfile
import com.utube.core.data.repository.AccountRepository
import com.utube.core.data.repository.RecommendationRepository
import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.model.PageToken
import com.utube.core.extractor.model.VideoPage
import com.utube.core.extractor.model.VideoSummary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

fun testProfile(name: String = "Me", accountId: String = "acc", pageId: String? = null) = YouTubeProfile(
    key = "$accountId/0/${pageId.orEmpty()}", accountId = accountId, name = name, handle = "@${name.lowercase()}",
    email = "${name.lowercase()}@example.com", avatarUrl = null, authUser = 0, pageId = pageId,
)

/** Answers from queues: each entry may be a value or a [Throwable] to throw. */
class FakeAccountRepository : AccountRepository {
    override val state = MutableStateFlow(AccountsState())
    val feedPages = ArrayDeque<Any>()
    val morePages = ArrayDeque<Any>()
    val signedInCookies = mutableListOf<String>()
    var signInResult: Any = listOf(testProfile())

    fun activate(profile: YouTubeProfile) = state.update { AccountsState((it.profiles - profile) + profile, profile) }

    override suspend fun signIn(cookies: String): List<YouTubeProfile> {
        signedInCookies += cookies
        val result = signInResult
        if (result is Throwable) throw result
        @Suppress("UNCHECKED_CAST")
        val profiles = result as List<YouTubeProfile>
        state.update { AccountsState(it.profiles + profiles, profiles.first()) }
        return profiles
    }

    override suspend fun select(profileKey: String?) =
        state.update { current -> current.copy(active = current.profiles.firstOrNull { it.key == profileKey }) }

    override suspend fun signOut(accountId: String) = state.update { current ->
        val profiles = current.profiles.filterNot { it.accountId == accountId }
        AccountsState(profiles, current.active?.takeIf { it in profiles })
    }

    override suspend fun personalFeed(): VideoPage {
        if (state.value.active == null) throw ExtractorException.SignedOut()
        return answer(feedPages.removeFirstOrNull())
    }

    override suspend fun personalFeedMore(page: PageToken): VideoPage = answer(morePages.removeFirstOrNull())

    val shortsPages = ArrayDeque<Any>()

    override suspend fun personalShorts(page: PageToken?): VideoPage = answer(shortsPages.removeFirstOrNull())

    /** What a sync returns, or throws when it's a [Throwable]. */
    var syncAnswer: Any = SubscriptionSync(found = 0, added = 0)
    var syncCalls = 0
    var dueSyncCalls = 0

    override suspend fun syncSubscriptions(): SubscriptionSync {
        syncCalls++
        return when (val answer = syncAnswer) {
            is Throwable -> throw answer
            else -> answer as SubscriptionSync
        }
    }

    override suspend fun syncSubscriptionsIfDue(): SubscriptionSync? {
        dueSyncCalls++
        return null
    }

    private fun answer(value: Any?): VideoPage = when (value) {
        is Throwable -> throw value
        is VideoPage -> value
        else -> VideoPage(emptyList(), null)
    }
}

class FakeRecommendationRepository : RecommendationRepository {
    val answers = ArrayDeque<Any>()
    val calls = mutableListOf<Boolean>()

    override suspend fun forYou(refresh: Boolean): List<VideoSummary> {
        calls += refresh
        return answer(answers.removeFirstOrNull())
    }

    val moreAnswers = ArrayDeque<Any>()
    val moreCalls = mutableListOf<List<String>>()

    override suspend fun forYouMore(listed: List<String>): List<VideoSummary> {
        moreCalls += listed
        return answer(moreAnswers.removeFirstOrNull())
    }

    @Suppress("UNCHECKED_CAST")
    private fun answer(value: Any?): List<VideoSummary> = when (value) {
        is Throwable -> throw value
        is List<*> -> value as List<VideoSummary>
        else -> emptyList()
    }
}
