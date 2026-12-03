package com.utube.core.ui.component

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

/** Calls [onNearEnd] when the last visible item comes within [threshold] items of the end. */
@Composable
fun LazyListState.OnNearEnd(threshold: Int = 4, onNearEnd: () -> Unit) {
    val callback by rememberUpdatedState(onNearEnd)
    LaunchedEffect(this, threshold) {
        snapshotFlow {
            val info = layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: return@snapshotFlow false
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 1 - threshold
        }
            .distinctUntilChanged()
            .filter { it }
            .collect { callback() }
    }
}
