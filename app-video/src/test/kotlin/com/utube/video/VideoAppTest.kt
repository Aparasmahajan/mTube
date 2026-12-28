package com.utube.video

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.utube.core.testing.testResolvedVideo
import com.utube.core.testing.testVideoSummary
import com.utube.core.ui.component.LocalTabReselected
import com.utube.core.ui.component.ToTopOrRefresh
import com.utube.core.ui.component.VideoCard
import com.utube.feature.library.LibraryActionsHost
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The whole app, with its real dependencies and no connection: pages, player and links hold together. */
@RunWith(RobolectricTestRunner::class)
@Config(application = UTubeApplication::class, sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VideoAppTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private var scenario: ActivityScenario<MainActivity>? = null

    private fun launch(link: String? = null) {
        val intent = Intent(ApplicationProvider.getApplicationContext<Context>(), MainActivity::class.java)
        if (link != null) intent.setAction(Intent.ACTION_VIEW).setData(Uri.parse(link))
        scenario = ActivityScenario.launch(intent)
        compose.waitForIdle()
    }

    private fun onActivity(block: (MainActivity) -> Unit) {
        checkNotNull(scenario).onActivity(block)
        compose.waitForIdle()
    }

    /** Beside the buttons: its middle is play/pause. */
    private fun openFloatingPlayer() {
        compose.onNode(hasClickLabel("Open Video aaaaaaaaaaa")).performTouchInput { click(Offset(width * 0.15f, height * 0.7f)) }
    }

    private fun isShown(description: String) =
        compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty()

    @After
    fun close() {
        scenario?.close()
    }

    @Test
    fun startsOnHome_andOpensEveryTab() {
        launch()
        listOf("Subscriptions", "You", "Shorts", "Home").forEach { tab ->
            compose.onAllNodes(hasTab(tab)).onFirst().performClick()
            compose.waitForIdle()
        }
        compose.onAllNodes(hasTab("Home")).onFirst().assertIsDisplayed()
    }

    @Test
    fun aPlayingVideoFloats_opens_shrinksUnderTheFinger_andCloses() {
        launch()
        onActivity { it.playback.play(testResolvedVideo("aaaaaaaaaaa")) }
        compose.onNodeWithContentDescription("Close player").assertIsDisplayed()

        openFloatingPlayer()
        compose.waitForIdle()
        assertTrue("open: no floating buttons", !isShown("Close player"))

        val root = compose.onAllNodes(isRoot()).onFirst()
        root.performTouchInput { swipe(Offset(centerX, height * 0.12f), Offset(centerX, height * 0.8f), durationMillis = 300) }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Close player").assertIsDisplayed()

        compose.onNodeWithContentDescription("Close player").performClick()
        compose.waitForIdle()
        assertTrue(!isShown("Close player"))
        onActivity { assertNull(it.playback.currentVideoId.value) }
    }

    @Test
    fun backMinimizesAnOpenPlayer() {
        launch()
        onActivity { it.playback.play(testResolvedVideo("aaaaaaaaaaa")) }
        openFloatingPlayer()
        compose.waitForIdle()

        onActivity { it.onBackPressedDispatcher.onBackPressed() }

        compose.onNodeWithContentDescription("Close player").assertIsDisplayed()
    }

    @Test
    fun aVideoLinkOpensThePlayer() {
        launch("https://youtu.be/aaaaaaaaaaa")
        compose.waitUntil(20_000) { compose.onAllNodes(hasText("Try again")).fetchSemanticsNodes().isNotEmpty() }
        assertTrue("open, not floating", !isShown("Close player"))
        assertTrue("the app under the player is out of reach", !isShown("Search"))
    }

    @Test
    fun aShortLinkOpensShorts_onAColdStart() {
        launch("https://www.youtube.com/shorts/aaaaaaaaaaa")
        compose.onNodeWithContentDescription("Like").assertIsDisplayed()
        compose.onNodeWithText("Comments").assertIsDisplayed()
    }

    @Test
    fun tappingTheOpenTab_goesToTheTop_andFromThereRefreshes() {
        launch()
        val taps = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        val list = LazyListState(firstVisibleItemIndex = 40)
        var refreshes = 0
        onActivity {
            it.setContent {
                CompositionLocalProvider(LocalTabReselected provides taps) {
                    list.ToTopOrRefresh { refreshes++ }
                    LazyColumn(state = list) { items(100) { BasicText("Row $it", Modifier.height(100.dp)) } }
                }
            }
        }

        taps.tryEmit(Unit)
        compose.waitForIdle()
        assertEquals(0, list.firstVisibleItemIndex)
        assertEquals(0, refreshes)

        taps.tryEmit(Unit)
        compose.waitForIdle()
        assertEquals(1, refreshes)
    }

    @Test
    fun cardButtons_like_andOpenComments() {
        launch()
        var opened: String? = null
        onActivity {
            it.setContent {
                LibraryActionsHost(
                    onVideoClick = {},
                    onChannelClick = {},
                    content = { VideoCard(testVideoSummary("aaaaaaaaaaa"), onClick = { opened = "aaaaaaaaaaa" }, showActions = true) },
                )
            }
        }
        compose.onNodeWithContentDescription("Like").assertIsOff().performClick()
        // Through the database and back.
        compose.waitUntil(10_000) {
            compose.onAllNodes(isOn()).fetchSemanticsNodes().isNotEmpty()
        }

        compose.onNodeWithContentDescription("Comments").performClick()
        // Without a connection, the sheet says so.
        compose.waitUntil(20_000) { compose.onAllNodes(hasText("Try again")).fetchSemanticsNodes().isNotEmpty() }
        assertNull("the buttons don't open the video", opened)
    }

    private fun hasText(text: String) = androidx.compose.ui.test.hasText(text)

    private fun hasTab(label: String) = hasText(label).and(
        SemanticsMatcher("is a tab") { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Role) == androidx.compose.ui.semantics.Role.Tab },
    )

    private fun hasClickLabel(label: String) =
        SemanticsMatcher("click label is $label") { it.config.getOrNull(SemanticsActions.OnClick)?.label == label }
}
