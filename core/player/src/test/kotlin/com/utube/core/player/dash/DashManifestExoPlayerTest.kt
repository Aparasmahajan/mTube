package com.utube.core.player.dash

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.dash.DashUtil
import androidx.media3.exoplayer.dash.manifest.DashManifest
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.dash.manifest.Representation
import com.utube.core.extractor.VideoExtractors
import com.utube.core.network.UserAgents
import com.utube.core.player.CodecSupport
import com.utube.core.player.PlaybackPlan
import com.utube.core.player.VideoCodec
import com.utube.core.player.audioFormat
import com.utube.core.player.planPlayback
import com.utube.core.player.videoFormat
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Feeds [DashManifestBuilder] output to ExoPlayer's own DASH parser (under Robolectric), and in
 * live mode loads the real segment indexes from googlevideo, the way the player does before the
 * first frame.
 */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DashManifestExoPlayerTest {

    private fun parse(xml: String): DashManifest =
        DashManifestParser().parse(Uri.parse("https://www.youtube.com/watch?v=test"), xml.byteInputStream())

    private fun DashManifest.representations(type: Int): List<Representation> =
        getPeriod(0).adaptationSets.filter { it.type == type }.flatMap { it.representations }

    @Test
    fun exoPlayerParsesTheManifest() {
        val video = listOf(videoFormat("vp9", 1080, 60, itag = 303), videoFormat("vp9", 720, itag = 302))
        val audio = listOf(audioFormat("audio/webm", 143_452))

        val manifest = parse(DashManifestBuilder.build(video, audio, durationMs = 634_566))

        assertEquals(634_566L, manifest.durationMs)
        assertEquals(false, manifest.dynamic)
        val videos = manifest.representations(C.TRACK_TYPE_VIDEO)
        assertEquals(listOf(1080, 720), videos.map { it.format.height })
        assertEquals(MimeTypes.VIDEO_VP9, videos.first().format.sampleMimeType)
        assertEquals(60f, videos.first().format.frameRate)
        assertEquals(video.first().url, videos.first().baseUrls.first().url)
        val index = videos.first().indexUri!!
        assertEquals(741L, index.start)
        assertEquals(2248L - 741L + 1, index.length)
        val audioRep = manifest.representations(C.TRACK_TYPE_AUDIO).single()
        assertEquals(MimeTypes.AUDIO_OPUS, audioRep.format.sampleMimeType)
        assertEquals(2, audioRep.format.channelCount)
    }

    @Test
    fun live_segmentIndexesLoadFromGooglevideo() = runBlocking {
        assumeTrue("live tests disabled", System.getProperty("utube.liveTests") == "true")
        val client = OkHttpClient()
        val video = VideoExtractors.create(client).getVideo(BIG_BUCK_BUNNY_4K)
        val plan = planPlayback(video, CodecSupport { it == VideoCodec.VP9 }) as PlaybackPlan.LocalDash
        val manifest = parse(plan.manifest)
        val dataSource = OkHttpDataSource.Factory(client).setUserAgent(UserAgents.DESKTOP).createDataSource()

        val checked = listOf(
            C.TRACK_TYPE_VIDEO to manifest.representations(C.TRACK_TYPE_VIDEO).first { it.format.height == 1080 },
            C.TRACK_TYPE_AUDIO to manifest.representations(C.TRACK_TYPE_AUDIO).first(),
        )
        for ((type, representation) in checked) {
            val index = DashUtil.loadChunkIndex(dataSource, type, representation)!!
            val totalUs = (0 until index.length).sumOf { index.durationsUs[it] }
            println("${representation.format.id} ${representation.format.codecs}: ${index.length} segments, ${totalUs / 1_000_000}s")
            assertTrue(index.length > 10)
            assertTrue("index covers ${totalUs}us", totalUs > 600_000_000L)

            // The first media segment is served as a byte range, as ExoPlayer requests it.
            val spec = DataSpec.Builder()
                .setUri(representation.baseUrls.first().url)
                .setPosition(index.offsets[0])
                .setLength(index.sizes[0].toLong())
                .build()
            val read = dataSource.run {
                open(spec)
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val n = read(buffer, 0, buffer.size)
                    if (n == C.RESULT_END_OF_INPUT) break
                    total += n
                }
                close()
                total
            }
            assertEquals(index.sizes[0].toLong(), read)
        }
    }

    private companion object {
        const val BIG_BUCK_BUNNY_4K = "aqz-KE-bpKQ"
    }
}
