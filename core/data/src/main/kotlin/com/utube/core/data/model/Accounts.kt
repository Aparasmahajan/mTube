package com.utube.core.data.model

/**
 * One identity of a signed-in YouTube account: the Google account's own channel or a brand
 * channel. The personal home feed is fetched as the active profile.
 */
data class YouTubeProfile(
    /** Stable id of this profile, unique across accounts. */
    val key: String,
    /** The sign-in it belongs to; signing out removes all of that sign-in's profiles. */
    val accountId: String,
    val name: String,
    val handle: String?,
    /** The Google account's email, when YouTube reported it. */
    val email: String?,
    val avatarUrl: String?,
    val authUser: Int,
    /** Set for brand channels. */
    val pageId: String?,
)

data class AccountsState(
    val profiles: List<YouTubeProfile> = emptyList(),
    /** Whose feed the home screen shows; null when personal feeds are off. */
    val active: YouTubeProfile? = null,
)

/** Result of copying a profile's YouTube subscriptions into the app's own list. */
data class SubscriptionSync(
    /** Channels the profile subscribes to on YouTube. */
    val found: Int,
    /** How many of them weren't in the app's list yet. */
    val added: Int,
)
