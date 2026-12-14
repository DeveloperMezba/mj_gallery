package com.mudlej.mjgallery.feature.browse

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.mudlej.mjgallery.preferences.PinnedMarker

internal val LocalPinnedMarker = staticCompositionLocalOf { PinnedMarker.PIN }

@Composable
internal fun Modifier.pinnedMarker(marked: Boolean, shape: Shape): Modifier {
    if (!marked) return this
    val pinned = stringResource(R.string.browse_pin_marker_pinned)
    if (LocalPinnedMarker.current != PinnedMarker.GLOW) return semantics { stateDescription = pinned }
    val glow = MaterialTheme.colorScheme.primary.toArgb()
    return drawWithCache {
        val reach = (size.minDimension / 150.dp.toPx()).coerceIn(0.5f, 1f)
        val path = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }.asAndroidPath()
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = glow
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = 6.dp.toPx() * reach
            maskFilter = android.graphics.BlurMaskFilter(7.dp.toPx() * reach, android.graphics.BlurMaskFilter.Blur.NORMAL)
        }
        onDrawBehind { drawIntoCanvas { it.nativeCanvas.drawPath(path, paint) } }
    }.semantics { stateDescription = pinned }
}

@Composable
internal fun PinnedName(
    marked: Boolean,
    fontSize: TextUnit,
    tint: Color,
    modifier: Modifier = Modifier,
    text: @Composable (Modifier) -> Unit,
) {
    if (!marked || LocalPinnedMarker.current != PinnedMarker.PIN) {
        text(modifier)
        return
    }
    val glyph = with(LocalDensity.current) { fontSize.toDp() } * 0.9f
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        text(Modifier.weight(1f, fill = false))
        Icon(Icons.Rounded.PushPin, null, Modifier.size(glyph), tint = tint)
    }
}
