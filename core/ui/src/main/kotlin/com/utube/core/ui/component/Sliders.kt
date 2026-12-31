package com.utube.core.ui.component

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable

/** A slider whose empty part is faint: in the plain black and white theme it would look as full as the rest. */
@Composable
fun quietSliderColors(): SliderColors {
    val rest = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f)
    return SliderDefaults.colors(
        inactiveTrackColor = rest,
        disabledInactiveTrackColor = rest.copy(alpha = 0.1f),
        activeTickColor = rest.copy(alpha = 0f),
        inactiveTickColor = rest.copy(alpha = 0f),
    )
}
