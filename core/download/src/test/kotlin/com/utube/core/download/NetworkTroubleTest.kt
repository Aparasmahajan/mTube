package com.utube.core.download

import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.UnavailableReason
import com.utube.core.extractor.model.SourceFailure
import java.io.IOException
import java.net.UnknownHostException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkTroubleTest {

    @Test
    fun aLostConnection_isWorthAnotherTry_alsoWhileLookingUpTheSong() {
        val lookup = ExtractorException.Network("Unable to resolve host", UnknownHostException("www.youtube.com"))

        assertTrue(IOException("HTTP 403").isNetworkTrouble)
        assertTrue(ExtractorException.AllSourcesFailed("song0000001", listOf(SourceFailure("newpipe", lookup))).isNetworkTrouble)
    }

    @Test
    fun aSongThatIsGone_isNot() {
        val gone = ExtractorException.ContentUnavailable(UnavailableReason.REMOVED, "Removed")

        assertFalse(ExtractorException.AllSourcesFailed("song0000001", listOf(SourceFailure("newpipe", gone))).isNetworkTrouble)
        assertFalse(IllegalStateException("Song is no longer available for this video").isNetworkTrouble)
    }
}
