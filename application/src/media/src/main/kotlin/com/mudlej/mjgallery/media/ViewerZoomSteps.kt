package com.mudlej.mjgallery.media

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntSize
import me.saket.telephoto.zoomable.DoubleClickToZoomListener
import me.saket.telephoto.zoomable.ZoomableState
import kotlin.math.max

private const val FILL_STEP_MINIMUM = 1.25f
private const val STEP_TOLERANCE = 0.05f

internal fun fillZoom(contentWidth: Float, contentHeight: Float, viewportWidth: Float, viewportHeight: Float): Float {
    if (contentWidth <= 0f || contentHeight <= 0f || viewportWidth <= 0f || viewportHeight <= 0f) return 1f
    val ratio = (viewportWidth / viewportHeight) / (contentWidth / contentHeight)
    return max(ratio, 1f / ratio)
}

internal const val FILL_TARGET = 0f

internal fun doubleTapSteps(fill: Float, target: Float, steps: Boolean = true): List<Float> {
    val fills = fill >= FILL_STEP_MINIMUM && fill < MAXIMUM_ZOOM
    val zoom = doubleTapTarget(target)
    return when {
        fills && target == FILL_TARGET -> listOf(fill)
        fills && steps -> listOf(fill, (fill * zoom).coerceAtMost(MAXIMUM_ZOOM))
        else -> listOf(zoom)
    }
}

internal fun nextDoubleTapZoom(current: Float, fill: Float, target: Float, steps: Boolean = true): Float? =
    doubleTapSteps(fill, target, steps).firstOrNull { it > current + STEP_TOLERANCE }

internal fun steppedDoubleTapZoom(
    target: () -> Float,
    steps: () -> Boolean = { true },
    content: () -> IntSize? = { null },
    viewport: () -> IntSize? = { null },
) =
    DoubleClickToZoomListener { state: ZoomableState, centroid: Offset ->
        val transformation = state.contentTransformation
        if (!transformation.isSpecified) return@DoubleClickToZoomListener
        val base = transformation.scaleMetadata.initialScale.scaleX
        val content = content()?.let { Size(it.width.toFloat(), it.height.toFloat()) } ?: transformation.contentSize
        val fill = viewport()?.let { fillZoom(content.width, content.height, it.width.toFloat(), it.height.toFloat()) } ?: 1f
        val next = nextDoubleTapZoom(transformation.scaleMetadata.userZoom, fill, target(), steps())
        if (next == null || base <= 0f) state.resetZoom() else state.zoomTo(next * base, centroid)
    }
