package com.utube.core.extractor.newpipe

import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.UnavailableReason
import java.io.IOException
import org.schabi.newpipe.extractor.exceptions.AccountTerminatedException
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ContentNotSupportedException
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException
import org.schabi.newpipe.extractor.exceptions.HttpResponseException
import org.schabi.newpipe.extractor.exceptions.PaidContentException
import org.schabi.newpipe.extractor.exceptions.PrivateContentException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException
import org.schabi.newpipe.extractor.exceptions.UnsupportedContentInCountryException
import org.schabi.newpipe.extractor.exceptions.YoutubeMusicPremiumContentException

/** Maps NewPipeExtractor's exception hierarchy onto [ExtractorException]. Order matters: most specific first. */
internal fun Throwable.toExtractorException(): ExtractorException {
    val message = message ?: this::class.java.simpleName
    fun unavailable(reason: UnavailableReason) = ExtractorException.ContentUnavailable(reason, message, this)

    return when (this) {
        is ExtractorException -> this
        is PrivateContentException -> unavailable(UnavailableReason.PRIVATE)
        is PaidContentException, is YoutubeMusicPremiumContentException -> unavailable(UnavailableReason.PAID)
        is AccountTerminatedException -> unavailable(UnavailableReason.REMOVED)
        is AgeRestrictedContentException -> unavailable(UnavailableReason.AGE_RESTRICTED)
        is GeographicRestrictionException, is UnsupportedContentInCountryException ->
            unavailable(UnavailableReason.GEO_BLOCKED)
        is ContentNotAvailableException ->
            unavailable(if (CONFIRM_AGE in message) UnavailableReason.AGE_RESTRICTED else UnavailableReason.OTHER)
        is ContentNotSupportedException -> unavailable(UnavailableReason.UNSUPPORTED)
        is ReCaptchaException, is SignInConfirmNotBotException -> ExtractorException.BotCheck(message, this)
        is HttpResponseException, is IOException -> ExtractorException.Network(message, this)
        else -> ExtractorException.ParsingFailed(message, this)
    }
}

/** YouTube's words, which NewPipe passes on without recognising them. */
private const val CONFIRM_AGE = "confirm your age"

/**
 * True when YouTube wants a sign-in for a reason that isn't recognised. It gives the reason only as
 * text in the viewer's language, so asking again in English can tell which it is.
 */
internal val Throwable.isUnexplainedSignIn: Boolean
    get() = this is ContentNotAvailableException && message.orEmpty().contains("LOGIN_REQUIRED") &&
        (toExtractorException() as? ExtractorException.ContentUnavailable)?.reason == UnavailableReason.OTHER

/**
 * True for failures that may be caused by stale cached state (player JS, client version) rather
 * than by the video itself — worth one retry after clearing NewPipe's caches.
 */
internal val Throwable.isStaleStateSuspect: Boolean
    get() = toExtractorException() is ExtractorException.ParsingFailed
