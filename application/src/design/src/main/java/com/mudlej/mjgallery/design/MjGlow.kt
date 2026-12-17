package com.mudlej.mjgallery.design

import android.graphics.BlurMaskFilter
import android.graphics.Paint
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

fun Modifier.mjGlow(shape: Shape, color: Color, fullSize: Dp = 150.dp): Modifier = drawWithCache {
    val reach = (size.minDimension / fullSize.toPx()).coerceIn(0.5f, 1f)
    val path = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }.asAndroidPath()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color.copy(alpha = color.alpha * GLOW_ALPHA).toArgb()
        style = Paint.Style.STROKE
        strokeWidth = 4.dp.toPx() * reach
        maskFilter = BlurMaskFilter(6.dp.toPx() * reach, BlurMaskFilter.Blur.NORMAL)
    }
    onDrawBehind { drawIntoCanvas { it.nativeCanvas.drawPath(path, paint) } }
}

private const val GLOW_ALPHA = 0.75f
