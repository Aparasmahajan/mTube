package com.utube.core.extractor.newpipe

import android.util.Log
import com.utube.core.extractor.ExtractorException
import com.utube.core.extractor.UnavailableReason
import com.utube.core.extractor.YouTubeIds
import com.utube.core.extractor.di.ExtractorDispatcher
import com.utube.core.extractor.model.ResolvedVideo
import com.utube.core.extractor.stream.StreamSource
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.runInterruptible
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.services.youtube.YoutubeJavaScriptPlayerManager
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.stream.ContentAvailability
import org.schabi.newpipe.extractor.stream.StreamInfo
import kotlin.coroutines.cancellation.CancellationException

/**
 * Primary [StreamSource], backed by NewPipeExtractor.
 *
 * NewPipe caches YouTube's player JS and client version. When YouTube rotates its player, the
 * cached copy can make parsing fail, so a parsing failure triggers one retry with fresh caches.
 */
internal class NewPipeStreamSource(
    private val fetchInfo: (url: String) -> StreamInfo,
    private val fetchInfoInEnglish: (url: String) -> StreamInfo,
    private val resetCaches: () -> Unit,
    private val dispatcher: CoroutineDispatcher,
) : StreamSource {

    @Inject
    constructor(
        initializer: NewPipeInitializer,
        @ExtractorDispatcher dispatcher: CoroutineDispatcher,
    ) : this(
        fetchInfo = { url ->
            initializer.ensureInitialized()
            StreamInfo.getInfo(ServiceList.YouTube, url)
        },
        fetchInfoInEnglish = { url ->
            initializer.ensureInitialized()
            val extractor = ServiceList.YouTube.getStreamExtractor(url)
            extractor.forceLocalization(Localization("en", "US"))
            StreamInfo.getInfo(extractor)
        },
        resetCaches = {
            YoutubeJavaScriptPlayerManager.clearAllCaches()
            YoutubeParsingHelper.resetClientVersion()
        },
        dispatcher = dispatcher,
    )

    override val name: String = NAME

    override suspend fun resolve(videoId: String): ResolvedVideo {
        val url = YouTubeIds.watchUrl(videoId)
        val info = try {
            runInterruptible(dispatcher) { fetchWithRetry(url) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw e.toExtractorException()
        }

        val streams = info.toStreamSet()
        if (!streams.isPlayable && info.contentAvailability == ContentAvailability.UPCOMING) {
            throw ExtractorException.ContentUnavailable(UnavailableReason.UPCOMING, "$videoId hasn't premiered yet")
        }
        return ResolvedVideo(details = info.toVideoDetails(), streams = streams, source = name)
    }

    private fun fetchWithRetry(url: String): StreamInfo {
        try {
            return fetchInfo(url)
        } catch (e: Exception) {
            if (e.isUnexplainedSignIn) return fetchInfoInEnglish(url)
            if (!e.isStaleStateSuspect) throw e
            Log.w(TAG, "Parsing failed for $url; clearing NewPipe caches and retrying once", e)
            resetCaches()
            return fetchInfo(url)
        }
    }

    companion object {
        const val NAME = "newpipe"
        private const val TAG = "NewPipeStreamSource"
    }
}
