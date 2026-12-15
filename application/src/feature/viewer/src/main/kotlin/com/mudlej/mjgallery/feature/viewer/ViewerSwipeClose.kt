package com.mudlej.mjgallery.feature.viewer

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val CloseDistance = 120.dp
private val CloseVelocity = 900.dp
private const val CLOSE_MILLIS = 150
private const val MIN_SCALE = 0.85f

internal fun swipeCloses(offset: Float, velocity: Float, distance: Float, minimumVelocity: Float): Boolean =
    offset > distance || velocity > minimumVelocity && offset > 0f

internal fun swipeStarts(dx: Float, dy: Float, held: Boolean): Boolean = (held || dy > 0f) && abs(dy) > abs(dx)

@Stable
internal class ViewerSwipeState {
    var offset by mutableFloatStateOf(0f)
        private set
    var extent by mutableFloatStateOf(1f)
    var closing by mutableStateOf(false)
        private set
    var held = false
        private set
    private var settle: Job? = null

    val active: Boolean get() = closing || held || offset > 0f
    val fraction: Float get() = (offset / (extent * 0.5f).coerceAtLeast(1f)).coerceIn(0f, 1f)
    val scale: Float get() = 1f - (1f - MIN_SCALE) * fraction

    fun grab(): Float {
        settle?.cancel()
        held = true
        return offset
    }

    fun letGo() {
        held = false
    }

    fun dragTo(value: Float) {
        settle?.cancel()
        offset = value.coerceAtLeast(0f)
    }

    fun release(scope: CoroutineScope, close: Boolean, onClosed: () -> Unit = {}) {
        settle?.cancel()
        if (close) closing = true
        settle = scope.launch {
            animate(offset, if (close) extent else 0f,
                animationSpec = if (close) tween(CLOSE_MILLIS) else spring(stiffness = Spring.StiffnessMediumLow)) { value, _ ->
                offset = value
            }
            if (close) onClosed()
        }
    }
}

internal fun Modifier.swipeToClose(
    state: ViewerSwipeState,
    scope: CoroutineScope,
    enabled: () -> Boolean,
    onClose: () -> Unit,
): Modifier = pointerInput(state) {
    val distance = CloseDistance.toPx()
    val minimumVelocity = CloseVelocity.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (state.closing || !enabled()) return@awaitEachGesture
        val base = state.grab()
        val slop = viewConfiguration.touchSlop
        var released = false
        try {
            val velocity = VelocityTracker()
            velocity.addPosition(down.uptimeMillis, down.position)
            var start: PointerInputChange? = null
            while (start == null) {
                val event = awaitPointerEvent()
                val change = event.single(down.id)?.takeIf { it.pressed && !it.isConsumed } ?: return@awaitEachGesture
                velocity.addPosition(change.uptimeMillis, change.position)
                val delta = change.position - down.position
                if (delta.getDistance() > slop) {
                    if (!swipeStarts(delta.x, delta.y, held = base > 0f) || !enabled()) return@awaitEachGesture
                    start = change
                }
            }
            start.consume()
            state.dragTo(base + start.position.y - down.position.y)
            while (!released) {
                val change = awaitPointerEvent().single(down.id) ?: break
                if (change.pressed && change.isConsumed) break
                velocity.addPosition(change.uptimeMillis, change.position)
                if (change.pressed) {
                    change.consume()
                    state.dragTo(base + change.position.y - down.position.y)
                } else {
                    released = true
                    state.release(scope, swipeCloses(state.offset, velocity.calculateVelocity().y, distance, minimumVelocity),
                        onClose)
                }
            }
        } finally {
            state.letGo()
            if (!released && state.offset > 0f) state.release(scope, close = false)
        }
    }
}

private fun PointerEvent.single(id: PointerId): PointerInputChange? =
    changes.singleOrNull()?.takeIf { it.id == id }
