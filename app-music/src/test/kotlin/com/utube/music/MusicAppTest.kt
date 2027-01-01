package com.utube.music

import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.core.view.children
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import com.utube.core.testing.testSong
import com.utube.feature.musicplayer.MusicPlayerViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The whole music app, with its real dependencies and no connection. */
@RunWith(RobolectricTestRunner::class)
@Config(application = UTubeApplication::class, sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MusicAppTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private lateinit var scenario: ActivityScenario<MainActivity>
    private lateinit var player: MusicPlayerViewModel

    private fun launch(vararg songs: String) {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { activity ->
            player = ViewModelProvider(activity)[MusicPlayerViewModel::class.java]
            songs.forEach { player.addToQueue(testSong(it)) }
        }
        compose.waitForIdle()
    }

    private fun tab(label: String) = compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and hasText(label))

    private fun isShown(description: String) = compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty()

    private fun openPlayer() {
        compose.onAllNodesWithText("Song song0000001").onFirst().performClick()
        compose.waitForIdle()
    }

    private fun drag(fromY: Float, toY: Float) {
        compose.onAllNodes(isRoot()).onFirst().performTouchInput {
            swipe(Offset(centerX, height * fromY), Offset(centerX, height * toY), durationMillis = 400)
        }
        compose.waitForIdle()
    }

    /**
     * Opens a dialog with [open], types [text] and taps [button]. A text field in a dialog never comes
     * to rest under Robolectric, so nothing here may wait for that: the clock is moved by hand, and the
     * dialog is reached past the test rule.
     */
    private fun answerDialog(text: String, button: String, open: () -> Unit) {
        compose.mainClock.autoAdvance = false
        open()
        compose.mainClock.advanceTimeBy(1_000)
        inEveryWindow { node -> node.config.getOrNull(SemanticsActions.SetText)?.action?.invoke(AnnotatedString(text)) == true }
        compose.mainClock.advanceTimeBy(1_000)
        inEveryWindow { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == button } &&
                node.config.getOrNull(SemanticsProperties.Disabled) == null &&
                node.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true
        }
        compose.mainClock.advanceTimeBy(1_000)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    /** Runs [action] on each node of each window until one takes it. */
    private fun inEveryWindow(action: (SemanticsNode) -> Boolean) {
        fun roots(view: View): Sequence<RootForTest> = sequence {
            if (view is RootForTest) yield(view)
            if (view is ViewGroup) view.children.forEach { yieldAll(roots(it)) }
        }
        scenario.onActivity {
            val windows = WindowInspector.getGlobalWindowViews()
            assertTrue(windows.asSequence().flatMap(::roots).flatMap { it.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true) }.any(action))
        }
    }

    @After
    fun close() {
        scenario.onActivity { player.close() }
        scenario.close()
    }

    @Test
    fun opensEveryTab() {
        launch()
        listOf("Samples", "Explore", "Library", "Home").forEach { label ->
            tab(label).performClick()
            compose.waitForIdle()
        }
        tab("Home").assertIsDisplayed()
        assertTrue("nothing to play, no bar", !isShown("Next"))
    }

    @Test
    fun settings_offerToSignIn_afterAWarning() {
        launch()
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.waitForIdle()

        compose.onNodeWithText("Sign in to YouTube").performScrollTo().performClick()
        compose.waitForIdle()

        compose.onNodeWithText("Sign in with an unofficial method?").assertIsDisplayed()
        compose.onNodeWithText("Continue").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Sign in to YouTube").fetchSemanticsNodes().size == 1 && !isShown("Settings") }
        assertTrue("the sign-in page has a way back", isShown("Back"))
    }

    @Test
    @Config(qualifiers = "+night")
    fun theTitle_isLight_inTheDarkTheme() {
        launch("song0000001")
        fun assertTitlesAreLight() {
            val titles = compose.onAllNodesWithText("Song song0000001", useUnmergedTree = true).fetchSemanticsNodes()
            assertTrue("a title is shown", titles.isNotEmpty())
            titles.forEach { title ->
                val layouts = mutableListOf<TextLayoutResult>()
                title.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
                assertTrue("light on dark", layouts.single().layoutInput.style.color.luminance() > 0.5f)
            }
        }
        assertTitlesAreLight()
        openPlayer()
        assertTitlesAreLight()
    }

    @Test
    fun thePlayer_opensAndShrinksUnderTheFinger_andClosesDownwards() {
        launch("song0000001", "song0000002")
        assertTrue(!isShown("Close player"))

        drag(fromY = 0.87f, toY = 0.2f)
        compose.onNodeWithContentDescription("Close player").assertIsDisplayed()
        compose.onNodeWithText("Sleep timer").assertExists()

        drag(fromY = 0.12f, toY = 0.75f)
        assertTrue(!isShown("Close player"))
        assertEquals("shrunk, still there", 2, player.state.value.queue.size)

        drag(fromY = 0.87f, toY = 0.99f)
        assertEquals("closed", 0, player.state.value.queue.size)
    }

    @Test
    fun back_shrinksTheOpenPlayer() {
        launch("song0000001")
        openPlayer()
        assertTrue(isShown("Close player"))

        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()

        assertTrue(!isShown("Close player"))
        assertEquals(1, player.state.value.queue.size)
    }

    @Test
    fun aLikedSong_isInTheLibrary() {
        launch("song0000001")
        openPlayer()
        compose.onNodeWithContentDescription("Like").performClick()
        compose.waitUntil(5_000) { isShown("Remove from liked songs") }
        compose.onNodeWithContentDescription("Close player").performClick()
        compose.waitForIdle()

        tab("Library").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Liked songs").performClick()

        compose.waitUntil(5_000) { compose.onAllNodesWithText("1 song").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun aSong_canBeSavedToANewPlaylist() {
        launch("song0000001")
        openPlayer()
        compose.onNodeWithText("Save").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("New playlist").fetchSemanticsNodes().isNotEmpty() }
        answerDialog("Mine", "Create") { compose.onNodeWithText("New playlist").performClick() }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Mine").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun playlists_canBeImported_fromTheLibrary() {
        launch()
        tab("Library").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Import playlists").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Choose a file").assertExists()
        compose.onNodeWithText("Playlist link").performTextInput("https://example.com")
        compose.onNodeWithText("Import").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("That isn't a link to a YouTube or Spotify playlist.").fetchSemanticsNodes().isNotEmpty() }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun enterOnAKeyboard_importsTheLink_andNothingElse() {
        launch()
        tab("Library").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Import playlists").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Playlist link").performTextInput("https://example.com")
        compose.onNodeWithText("https://example.com").performKeyInput { pressKey(Key.Enter) }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("That isn't a link to a YouTube or Spotify playlist.").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Choose a file").assertExists()
    }

    @Test
    fun theEqualizer_opensFromThePlayerAndTheSettings() {
        launch("song0000001")
        openPlayer()
        compose.onNodeWithText("Equalizer").performScrollTo().performClick()
        compose.waitForIdle()
        // Untouched so far, which isn't a curve of one's own.
        compose.onNodeWithText("Custom").assertDoesNotExist()
        compose.onNodeWithContentDescription("Equalizer").performClick()
        compose.onNodeWithText("Bass booster").performClick()
        compose.waitForIdle()
        val lowest = compose.onNodeWithContentDescription("31 Hz").fetchSemanticsNode()
        assertEquals("+5.5 dB", lowest.config[SemanticsProperties.StateDescription])
        compose.onNodeWithContentDescription("1 kHz").performTouchInput { down(center); moveBy(Offset(0f, -height * 0.2f)); up() }
        compose.waitForIdle()
        compose.onNodeWithText("Custom").assertExists()
        compose.onNodeWithText("Reset").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Flat").assertExists()
    }

    @Test
    fun theCrossfade_isKept() {
        launch()
        fun openSettings() {
            compose.onNodeWithContentDescription("Settings").performClick()
            compose.waitForIdle()
        }
        openSettings()
        compose.onNodeWithContentDescription("Crossfade").performScrollTo().performTouchInput { click(center) }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("6 s").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Crossfade").performTouchInput { click(Offset(width * 0.75f, centerY)) }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("9 s").fetchSemanticsNodes().isNotEmpty() }

        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForIdle()
        openSettings()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("9 s").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun theSpeed_isShownOnItsButton() {
        launch("song0000001")
        openPlayer()
        compose.onNodeWithText("Speed").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("1.5×").performClick()
        compose.waitForIdle()

        assertEquals(1.5f, player.state.value.speed)
    }

    @Test
    fun theSleepTimer_countsDown_andTurnsOff() {
        launch("song0000001")
        openPlayer()
        compose.onNodeWithText("Sleep timer").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("30 minutes").performClick()
        compose.waitForIdle()

        val shown = compose.onAllNodes(hasText("30:00") or hasText("29:", substring = true)).onFirst()
        shown.assertExists()
        shown.performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Turn off").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Sleep timer").assertExists()
    }

    @Test
    fun theSleepTimer_takesAnyTime() {
        launch("song0000001")
        openPlayer()
        compose.onNodeWithText("Sleep timer").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Custom time").performScrollTo()
        answerDialog("90", "Set") { compose.onNodeWithText("Custom time").performClick() }

        compose.onAllNodes(hasText("1:30:00") or hasText("1:29:", substring = true)).onFirst().assertExists()
    }

    @Test
    fun theRelatedTab_opensBesideTheQueue() {
        launch("song0000001")
        openPlayer()
        compose.onNodeWithText("RELATED").performClick()
        compose.waitForIdle()

        compose.onAllNodesWithText("Up next", ignoreCase = true).onFirst().assertExists()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Try again").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun shuffling_showsTheQueueAsItPlays_andTurningItOffBringsTheOrderBack() {
        val songs = (10..29).map { "song00000$it" }
        launch(*songs.toTypedArray())
        fun queue() = player.state.value.queue.map { it.videoId }
        assertEquals(songs, queue())

        scenario.onActivity { player.toggleShuffle() }
        compose.waitForIdle()
        val shuffled = queue()
        assertEquals(songs, shuffled.sorted())
        assertNotEquals(songs, shuffled)
        repeat(3) {
            val upNext = shuffled[player.state.value.currentIndex + 1]
            scenario.onActivity { player.next() }
            compose.waitForIdle()
            assertEquals(upNext, player.state.value.current?.videoId)
        }

        scenario.onActivity { player.toggleShuffle() }
        compose.waitForIdle()
        assertEquals(songs, queue())
        assertEquals("the song plays on", shuffled[3], player.state.value.current?.videoId)
    }

    @Test
    fun theQueue_isReorderedByDragging() {
        launch("song0000001", "song0000002", "song0000003")
        openPlayer()
        compose.onNodeWithText("UP NEXT").performClick()
        compose.waitForIdle()
        val handles = compose.onAllNodesWithContentDescription("Move in the queue")
        val step = handles.fetchSemanticsNodes().let { it[1].positionInRoot.y - it[0].positionInRoot.y }
        handles[2].performTouchInput {
            // The node is the whole row; the handle is at its start.
            down(Offset(24.dp.toPx(), centerY))
        }
        // One at a time, so that the list is drawn in between, as under a finger.
        repeat(20) { handles.onFirst().performTouchInput { moveBy(Offset(0f, -step / 10)) } }
        handles.onFirst().performTouchInput { up() }
        compose.waitForIdle()

        assertEquals(listOf("song0000003", "song0000001", "song0000002"), player.state.value.queue.map { it.videoId })
    }
}
