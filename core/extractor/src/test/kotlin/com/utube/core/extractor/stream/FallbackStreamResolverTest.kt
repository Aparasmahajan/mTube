package com.utube.core.extractor.stream

import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.UnavailableReason
import com.utube.core.extractor.model.ResolvedVideo
import com.utube.core.extractor.testing.playableVideo
import com.utube.core.extractor.testing.unplayableVideo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class FallbackStreamResolverTest {

    private class FakeSource(
        override val name: String,
        private val behavior: (String) -> ResolvedVideo,
    ) : StreamSource {
        override suspend fun resolve(videoId: String) = behavior(videoId)
    }

    private class FailingSource(override val name: String, private val error: Exception) : StreamSource {
        var calls = 0
        override suspend fun resolve(videoId: String): ResolvedVideo {
            calls++
            throw error
        }
    }

    private fun failing(name: String, error: Exception) = FailingSource(name, error)

    @Test
    fun firstSourceSucceeds_laterSourcesUntouched() = runTest {
        val second = failing("second", ExtractorException.Network("unused"))
        val resolver = FallbackStreamResolver(listOf(FakeSource("first") { playableVideo(it) }, second))

        val result = resolver.resolve("abcdefghijk")

        assertEquals("first", result.source)
        assertTrue(result.failedAttempts.isEmpty())
        assertEquals(0, second.calls)
    }

    @Test
    fun nonTerminalFailure_fallsThroughAndIsRecorded() = runTest {
        val parsing = ExtractorException.ParsingFailed("player changed")
        val resolver = FallbackStreamResolver(
            listOf(failing("broken", parsing), FakeSource("backup") { playableVideo(it) }),
        )

        val result = resolver.resolve("abcdefghijk")

        assertEquals("backup", result.source)
        assertEquals(listOf("broken"), result.failedAttempts.map { it.source })
        assertSame(parsing, result.failedAttempts.single().error)
    }

    @Test
    fun emptyStreams_countAsFailure() = runTest {
        val resolver = FallbackStreamResolver(
            listOf(FakeSource("empty") { unplayableVideo(it) }, FakeSource("good") { playableVideo(it) }),
        )

        val result = resolver.resolve("abcdefghijk")

        assertEquals("good", result.source)
        assertTrue(result.failedAttempts.single().error is ExtractorException.NoPlayableStreams)
    }

    @Test
    fun terminalFailure_stopsTheChain() = runTest {
        val private = ExtractorException.ContentUnavailable(UnavailableReason.PRIVATE, "private video")
        val backup = failing("backup", ExtractorException.Network("unused"))
        val resolver = FallbackStreamResolver(listOf(failing("primary", private), backup))

        try {
            resolver.resolve("abcdefghijk")
            fail("expected ContentUnavailable")
        } catch (e: ExtractorException.ContentUnavailable) {
            assertSame(private, e)
        }
        assertEquals(0, backup.calls)
    }

    @Test
    fun ageRestricted_isNotTerminal() = runTest {
        val resolver = FallbackStreamResolver(
            listOf(
                failing("primary", ExtractorException.ContentUnavailable(UnavailableReason.AGE_RESTRICTED, "18+")),
                FakeSource("proxy") { playableVideo(it) },
            ),
        )

        assertEquals("proxy", resolver.resolve("abcdefghijk").source)
    }

    @Test
    fun allSourcesFail_reportsEveryFailureInOrder() = runTest {
        val resolver = FallbackStreamResolver(
            listOf(
                failing("a", ExtractorException.BotCheck("captcha")),
                failing("b", ExtractorException.Network("timeout")),
            ),
        )

        try {
            resolver.resolve("abcdefghijk")
            fail("expected AllSourcesFailed")
        } catch (e: ExtractorException.AllSourcesFailed) {
            assertEquals(listOf("a", "b"), e.failures.map { it.source })
            assertTrue(e.message!!.contains("captcha") && e.message!!.contains("timeout"))
        }
    }

    @Test
    fun unexpectedException_isWrappedAndFallsThrough() = runTest {
        val resolver = FallbackStreamResolver(
            listOf(failing("buggy", IllegalStateException("npe-ish")), FakeSource("good") { playableVideo(it) }),
        )

        val result = resolver.resolve("abcdefghijk")

        assertTrue(result.failedAttempts.single().error is ExtractorException.ParsingFailed)
    }

    @Test(expected = CancellationException::class)
    fun cancellation_isNotSwallowed() = runTest {
        val backup = failing("backup", ExtractorException.Network("unused"))
        FallbackStreamResolver(listOf(failing("cancelled", CancellationException("stop")), backup))
            .resolve("abcdefghijk")
    }

    @Test
    fun disabledSource_isSkippedAndNotRecorded() = runTest {
        val disabled = object : StreamSource {
            override val name = "off"
            override suspend fun isEnabled() = false
            override suspend fun resolve(videoId: String): ResolvedVideo = fail("disabled source called") as Nothing
        }
        val primary = failing("primary", ExtractorException.Network("down"))

        try {
            FallbackStreamResolver(listOf(primary, disabled)).resolve("abcdefghijk")
            fail("expected AllSourcesFailed")
        } catch (e: ExtractorException.AllSourcesFailed) {
            assertEquals(listOf("primary"), e.failures.map { it.source })
        }
    }
}
