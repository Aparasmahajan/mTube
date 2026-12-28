package com.utube.feature.watch

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.utube.core.extractor.model.Storyboard
import com.utube.core.testing.idlePlayer
import com.utube.feature.watch.player.FILM_STRIP_TAG
import com.utube.feature.watch.player.FilmStrip
import com.utube.feature.watch.player.PRECISE_TIME_TAG
import com.utube.feature.watch.player.SeekBar
import com.utube.feature.watch.player.StripScale
import com.utube.feature.watch.player.preciseTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h800dp-mdpi")
class FilmStripTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private var scenario: ActivityScenario<ComponentActivity>? = null

    /** 100 px cells of 2 s at mdpi (56 dp high), for a video of 100 s. */
    private val storyboard = Storyboard(listOf("https://example.com/sheet.jpg"), 100, 56, 10, 10, 60, 2_000)
    private val player = RecordingPlayer(position = 7_000)
    private var done = 0

    @Before
    fun registerActivity() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        shadowOf(context.packageManager).addActivityIfNotPresent(ComponentName(context, ComponentActivity::class.java))
    }

    @After
    fun close() {
        scenario?.close()
    }

    private fun show(content: @Composable () -> Unit) {
        val intent = Intent(ApplicationProvider.getApplicationContext(), ComponentActivity::class.java)
        scenario = ActivityScenario.launch<ComponentActivity>(intent).onActivity { it.setContent(content = content) }
        compose.waitForIdle()
    }

    private fun showStrip(startMs: Long) = show { FilmStrip(player, storyboard, startMs, 100_000, onDone = { done++ }) }

    /** The strip leaves the player a moment between two seeks. */
    private fun waitForSeek() {
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()
    }

    private fun shownTime() = compose.onNodeWithTag(PRECISE_TIME_TAG)

    @Test
    fun opensAtTheFrameAskedFor_andPauses() {
        showStrip(31_000)

        shownTime().assertTextEquals("0:31.0")
        assertEquals(false, player.isPlayRequested)
        assertEquals(31_000L, player.position)
    }

    @Test
    fun slidingTheStrip_movesTheVideo_andPlayGoesOnFromThere() {
        showStrip(30_000)

        // A slow drag, so there's no fling after it.
        compose.onNodeWithTag(FILM_STRIP_TAG).performTouchInput {
            down(center)
            repeat(20) { moveBy(Offset(-10f, 0f), delayMillis = 50) }
            repeat(5) { moveBy(Offset.Zero, delayMillis = 100) }
            up()
        }
        compose.waitForIdle()

        // 200 px, less what starts a drag, at 50 px a second.
        assertTrue("at ${player.position}", player.position in 33_000L..34_100L)

        compose.onNodeWithContentDescription("Play from here").performClick()
        assertTrue(player.isPlayRequested)
        assertEquals(1, done)
    }

    @Test
    fun frameSteps_areSmallerThanThePixels() {
        showStrip(30_000)

        repeat(3) { compose.onNodeWithContentDescription("Next frame").performClick() }
        waitForSeek()
        assertEquals(30_099L, player.position)

        compose.onNodeWithContentDescription("Previous frame").performClick()
        waitForSeek()
        assertEquals(30_066L, player.position)
    }

    @Test
    fun closing_goesBackToWhereItWas() {
        showStrip(50_000)

        compose.onNodeWithContentDescription("Back to where it was").performClick()

        assertEquals(7_000L, player.position)
        assertTrue("it was playing", player.isPlayRequested)
        assertEquals(1, done)
    }

    @Test
    fun theEnd_isNeverReached_soTheNextVideoDoesNotStart() {
        showStrip(100_000)

        assertEquals(99_500L, player.position)
    }

    @Test
    fun pullingUpFromTheSeekBar_opensTheStrip_insteadOfSeeking() {
        var sought: Long? = null
        var pulledAt: Long? = null
        var scrub: Long? = null
        show {
            Box(Modifier.padding(top = 300.dp)) {
                SeekBar(
                    0, 0, 100_000, emptyList(), emptyList(),
                    onScrub = { scrub = it }, onSeek = { sought = it },
                    modifier = Modifier.fillMaxWidth().height(24.dp).testTag("bar"), onPullUp = { pulledAt = it },
                )
            }
        }
        val bar = compose.onNodeWithTag("bar")

        bar.performTouchInput {
            down(Offset(100f, 12f))
            moveTo(Offset(200f, 12f))
        }
        assertEquals(50_000L, scrub)
        bar.performTouchInput {
            moveTo(Offset(200f, -60f))
            moveTo(Offset(300f, -60f))
            up()
        }
        assertEquals(50_000L, pulledAt)
        assertNull(scrub)
        assertNull(sought)

        bar.performTouchInput {
            down(Offset(100f, 12f))
            moveTo(Offset(300f, 12f))
            up()
        }
        assertEquals(75_000L, sought)
    }

    @Test
    fun scale_goesBothWays() {
        val scale = StripScale(cellPx = 200, frameDurationMs = 5_000)
        assertEquals(StripScale.Place(2, 100), scale.placeOf(12_500))
        assertEquals(12_500L, scale.positionOf(StripScale.Place(2, 100)))
        assertEquals("no cells past the end", 3, scale.frameCount(total = 10, durationMs = 12_500))
        assertEquals("1:05.4", preciseTime(65_430))
    }
}

/** Remembers where it was sent, and otherwise does nothing. */
private class RecordingPlayer(var position: Long, var isPlayRequested: Boolean = true) : Player by idlePlayer() {
    override fun getPlayWhenReady() = isPlayRequested
    override fun getCurrentPosition() = position
    override fun getCurrentTracks(): Tracks = Tracks.EMPTY
    override fun seekTo(positionMs: Long) {
        position = positionMs
    }

    override fun play() {
        isPlayRequested = true
    }

    override fun pause() {
        isPlayRequested = false
    }
}
