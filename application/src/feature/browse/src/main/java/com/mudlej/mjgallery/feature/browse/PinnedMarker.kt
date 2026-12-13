package com.mudlej.mjgallery.feature.browse

import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp

internal enum class PinnedMarkerStyle { GLOW, EDGE, LIFT }

internal val PinnedMarkerChoice = PinnedMarkerStyle.GLOW

@Composable
internal fun Modifier.pinnedMarker(marked: Boolean, shape: Shape): Modifier = if (!marked) {
    this
} else when (PinnedMarkerChoice) {
    PinnedMarkerStyle.GLOW -> {
        val glow = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f).toArgb()
        drawWithCache {
            val path = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }.asAndroidPath()
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = glow
                setShadowLayer(14.dp.toPx(), 0f, 0f, glow)
            }
            onDrawBehind { drawIntoCanvas { it.nativeCanvas.drawPath(path, paint) } }
        }
    }
    PinnedMarkerStyle.EDGE -> border(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.9f), shape)
    PinnedMarkerStyle.LIFT -> shadow(elevation = 8.dp, shape = shape, clip = false)
}
