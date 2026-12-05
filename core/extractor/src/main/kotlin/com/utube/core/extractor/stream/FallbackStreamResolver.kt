package com.utube.core.extractor.stream

import android.util.Log
import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.model.ResolvedVideo
import com.utube.core.extractor.model.SourceFailure
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

/**
 * Tries each [StreamSource] in order and returns the first result that has playable streams.
 *
 * - A terminal error (private, removed, paid…) stops the chain: no other source can do better.
 * - Anything else (parsing break, bot check, network, empty streams) falls through to the next source.
 * - Every failure is recorded on the result or the final [ExtractorException.AllSourcesFailed],
 *   so breakages can be measured (docs/RESEARCH_NOTES.md, question 2).
 */
class FallbackStreamResolver @Inject constructor(
    private val sources: List<@JvmSuppressWildcards StreamSource>,
) {
    init {
        require(sources.isNotEmpty()) { "At least one StreamSource is required" }
    }

    suspend fun resolve(videoId: String): ResolvedVideo {
        val failures = mutableListOf<SourceFailure>()

        for (source in sources) {
            if (!source.isEnabled()) continue
            val error: ExtractorException = try {
                val result = source.resolve(videoId)
                if (result.streams.isPlayable) {
                    if (failures.isNotEmpty()) {
                        Log.w(TAG, "$videoId served by ${source.name} after ${failures.size} failed source(s)")
                    }
                    return result.copy(source = source.name, failedAttempts = failures.toList())
                }
                ExtractorException.NoPlayableStreams(videoId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: ExtractorException) {
                e
            } catch (e: Exception) {
                ExtractorException.ParsingFailed("Unexpected error in ${source.name}: $e", e)
            }

            Log.w(TAG, "${source.name} failed for $videoId: ${error::class.simpleName}: ${error.message}")
            failures += SourceFailure(source.name, error)
            if (error.isTerminal) throw error
        }

        throw ExtractorException.AllSourcesFailed(videoId, failures)
    }

    private companion object {
        const val TAG = "StreamResolver"
    }
}
