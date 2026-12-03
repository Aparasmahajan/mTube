package com.utube.core.extractor.newpipe

import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.UnavailableReason
import java.io.IOException
import java.net.SocketTimeoutException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.exceptions.AccountTerminatedException
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ContentNotSupportedException
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException
import org.schabi.newpipe.extractor.exceptions.PaidContentException
import org.schabi.newpipe.extractor.exceptions.ParsingException
import org.schabi.newpipe.extractor.exceptions.PrivateContentException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException

class NewPipeErrorsTest {

    private fun reasonOf(t: Throwable) =
        (t.toExtractorException() as ExtractorException.ContentUnavailable).reason

    @Test
    fun contentRestrictions_mapToReasons() {
        assertEquals(UnavailableReason.PRIVATE, reasonOf(PrivateContentException("p")))
        assertEquals(UnavailableReason.PAID, reasonOf(PaidContentException("p")))
        assertEquals(UnavailableReason.REMOVED, reasonOf(AccountTerminatedException("t")))
        assertEquals(UnavailableReason.AGE_RESTRICTED, reasonOf(AgeRestrictedContentException("a")))
        assertEquals(UnavailableReason.GEO_BLOCKED, reasonOf(GeographicRestrictionException("g")))
        assertEquals(UnavailableReason.UNSUPPORTED, reasonOf(ContentNotSupportedException("u")))
        assertEquals(UnavailableReason.OTHER, reasonOf(ContentNotAvailableException("x")))
    }

    @Test
    fun terminality_followsReason() {
        assertTrue(PrivateContentException("p").toExtractorException().isTerminal)
        assertFalse(AgeRestrictedContentException("a").toExtractorException().isTerminal)
        assertFalse(ContentNotAvailableException("x").toExtractorException().isTerminal)
    }

    @Test
    fun infrastructureFailures_mapToTheirTypes() {
        assertTrue(ReCaptchaException("captcha", "https://x").toExtractorException() is ExtractorException.BotCheck)
        assertTrue(IOException("io").toExtractorException() is ExtractorException.Network)
        assertTrue(SocketTimeoutException("slow").toExtractorException() is ExtractorException.Network)
        assertTrue(ParsingException("changed").toExtractorException() is ExtractorException.ParsingFailed)
        assertTrue(IllegalStateException("bug").toExtractorException() is ExtractorException.ParsingFailed)
    }

    @Test
    fun originalExceptionIsKeptAsCause() {
        val original = ParsingException("could not find player")
        assertSame(original, original.toExtractorException().cause)
    }

    @Test
    fun onlyParsingFailuresTriggerCacheResetRetry() {
        assertTrue(ParsingException("changed").isStaleStateSuspect)
        assertFalse(PrivateContentException("p").isStaleStateSuspect)
        assertFalse(ReCaptchaException("c", "u").isStaleStateSuspect)
        assertFalse(IOException("io").isStaleStateSuspect)
    }
}
