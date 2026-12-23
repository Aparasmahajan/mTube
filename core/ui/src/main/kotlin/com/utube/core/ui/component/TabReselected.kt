package com.utube.core.ui.component

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.emptyFlow

/** Emits when the tab already open is tapped again, provided by the app. */
val LocalTabReselected = staticCompositionLocalOf<Flow<Unit>> { emptyFlow() }

/** Runs [action] when the tab already open is tapped again. */
@Composable
fun OnTabReselected(action: suspend () -> Unit) {
    val reselected = LocalTabReselected.current
    val current by rememberUpdatedState(action)
    LaunchedEffect(reselected) { reselected.collectLatest { current() } }
}

/** As in YouTube's tabs: tapping the open tab goes to the top, and from there it refreshes. */
@Composable
fun LazyListState.ToTopOrRefresh(onRefresh: () -> Unit) = OnTabReselected {
    if (firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0) {
        onRefresh()
    } else {
        // From far down, only the last part of the way is animated.
        if (firstVisibleItemIndex > SCROLLED_ITEMS) scrollToItem(SCROLLED_ITEMS)
        animateScrollToItem(0)
    }
}

private const val SCROLLED_ITEMS = 6
