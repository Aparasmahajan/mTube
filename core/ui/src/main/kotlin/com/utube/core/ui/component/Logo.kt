package com.utube.core.ui.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The app's mark (same shape as the launcher icon) and a wordmark. */
@Composable
fun AppLogo(
    name: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Canvas(Modifier.size(width = 28.dp, height = 20.dp)) {
            drawRoundRect(color = LogoRed, cornerRadius = CornerRadius(size.height * 0.28f))
            val triangle = Path().apply {
                moveTo(size.width * 0.40f, size.height * 0.28f)
                lineTo(size.width * 0.40f, size.height * 0.72f)
                lineTo(size.width * 0.66f, size.height * 0.50f)
                close()
            }
            drawPath(triangle, Color.White)
        }
        Text(
            text = name,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.8).sp,
        )
    }
}

/** Launcher icon background color. */
private val LogoRed = Color(0xFFC4161C)
