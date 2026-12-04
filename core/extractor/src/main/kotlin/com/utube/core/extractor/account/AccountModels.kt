package com.utube.core.extractor.account

import com.utube.core.extractor.model.Thumbnail

/**
 * What a signed-in request needs: the `youtube.com` cookies of a browser session, and which
 * identity in it to act as.
 *
 * These cookies are as good as the account's password while they last. Keep them encrypted at
 * rest and never log them.
 */
class YouTubeCredentials(
    /** The `Cookie` header value for `https://www.youtube.com`, e.g. `SAPISID=…; SID=…`. */
    val cookies: String,
    /** Which Google account in the cookie jar, as YouTube's `authuser` index (0 = the first). */
    val authUser: Int = 0,
    /** Set to act as a brand channel instead of the Google account's own channel. */
    val pageId: String? = null,
) {
    /** Cookie values by name. */
    val cookieMap: Map<String, String> by lazy { parseCookies(cookies) }

    /** True when the cookies hold what signed-in API calls are authorized with. */
    val isSignedIn: Boolean get() = cookieMap[SAPISID] != null || cookieMap[SECURE_3P_APISID] != null

    override fun toString() = "YouTubeCredentials(authUser=$authUser, pageId=$pageId, cookies=<${cookieMap.size} hidden>)"

    companion object {
        internal const val SAPISID = "SAPISID"
        internal const val SECURE_1P_APISID = "__Secure-1PAPISID"
        internal const val SECURE_3P_APISID = "__Secure-3PAPISID"

        fun parseCookies(header: String): Map<String, String> = header.split(';').mapNotNull { part ->
            val eq = part.indexOf('=')
            if (eq <= 0) null else part.substring(0, eq).trim() to part.substring(eq + 1).trim()
        }.toMap()
    }
}

/**
 * One identity a signed-in session can act as: the Google account's own channel, or one of its
 * brand channels.
 */
data class YouTubeIdentity(
    val name: String,
    /** `@handle`, when the identity has a channel. */
    val handle: String?,
    /** The Google account's email, from the section header (the same for its brand channels). */
    val email: String?,
    val avatars: List<Thumbnail>,
    /** The Google account's `authuser` index in the session. */
    val authUser: Int,
    /** Null for the Google account itself, set for a brand channel. */
    val pageId: String?,
    val hasChannel: Boolean,
    /** The identity YouTube currently treats as active. */
    val isSelected: Boolean,
)

/** A channel the signed-in identity subscribes to on YouTube. */
data class SubscribedChannel(val id: String, val name: String, val avatars: List<Thumbnail>)
