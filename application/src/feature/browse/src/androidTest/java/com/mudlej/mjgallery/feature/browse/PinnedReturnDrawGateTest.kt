package com.mudlej.mjgallery.feature.browse

import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Remeasurement
import androidx.compose.ui.layout.RemeasurementModifier
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mudlej.mjgallery.design.MjGalleryTheme
import com.mudlej.mjgallery.domain.media.MediaKey
import com.mudlej.mjgallery.domain.media.MediaKind
import com.mudlej.mjgallery.domain.media.MediaTile
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PinnedReturnDrawGateTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test fun pinnedReturnIsPlacedWhileTheReturnBlocksDrawing() {
        val pins = (1L..6L).map { id ->
            val key = requireNotNull(MediaKey.create("external_primary", MediaKind.IMAGE, id).getOrNull())
            MediaTile(key, "$id.jpg", "image/jpeg", 10, 10, 0, 0, id, 1, 1)
        }
        val fixture = TimelineScreenFixture(createComposeRule())
        val values = (0 until 60).map { fixture.item(it + 1L, it, startsDay = it == 0) }
        val state = fixture.content(itemCount = 60)
        val target = mutableStateOf<PinnedReturnTarget?>(null)
        val placedTiles = AtomicInteger()
        val reloaded = mutableStateOf(false)
        val gridPreview = TimelinePreview { _, _, _, _, modifier ->
            Box(modifier) { Box(Modifier.size(if (reloaded.value) 8.dp else 4.dp)) }
        }
        val preview = TimelinePreview { _, _, _, _, modifier -> Box(modifier.onPlaced { placedTiles.incrementAndGet() }) }
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            lateinit var gate: DrawGate
            scenario.onActivity { activity ->
                gate = DrawGate(activity.window.decorView)
                activity.setContent {
                    val items = remember { flowOf(PagingData.from(values.map { TimelinePagingItem(state.generationIdentity, it) })) }
                        .collectAsLazyPagingItems()
                    CompositionLocalProvider(LocalDensity provides Density(1f)) {
                        MjGalleryTheme {
                            Box(Modifier.fillMaxSize().then(gate)) {
                                TimelineScreen(state, items, state.generationIdentity, GRID, fixture.callbacks(), gridPreview,
                                    EMPTY_PREFETCH, Modifier.width(360.dp).height(500.dp),
                                    pinnedStrip = { PinnedStrip(pins, preview, null, returnTarget = target.value) },
                                    pinnedReturn = target.value)
                            }
                        }
                    }
                }
            }
            assertTrue("The pinned row was never laid out", waitFor(5_000) { placedTiles.get() >= pins.size })
            SystemClock.sleep(300)
            val pending = PinnedReturnTarget("return", pins[0].key)
            instrumentation.runOnMainSync {
                gate.block()
                reloaded.value = true
                target.value = pending
            }
            val placed = waitFor(2_000) { pending.placed }
            instrumentation.runOnMainSync { gate.release() }
            assertTrue("Drawing was not held while returning", gate.cancelled > 0)
            assertTrue("The pinned return waited for a draw that the return itself holds back", placed)
        }
    }

    private fun waitFor(timeoutMillis: Long, done: () -> Boolean): Boolean {
        val end = SystemClock.uptimeMillis() + timeoutMillis
        while (SystemClock.uptimeMillis() < end) {
            var result = false
            instrumentation.runOnMainSync { result = done() }
            if (result) return true
            SystemClock.sleep(16)
        }
        return false
    }

    private class DrawGate(private val view: View) : ViewTreeObserver.OnPreDrawListener, RemeasurementModifier {
        private var blocked = false
        private var measurement: Remeasurement? = null
        var cancelled = 0
            private set

        override fun onRemeasurementAvailable(remeasurement: Remeasurement) { measurement = remeasurement }

        fun block() {
            blocked = true
            view.viewTreeObserver.addOnPreDrawListener(this)
            view.invalidate()
        }

        fun release() {
            blocked = false
            view.viewTreeObserver.removeOnPreDrawListener(this)
            view.invalidate()
        }

        override fun onPreDraw(): Boolean {
            if (blocked) {
                cancelled++
                measurement?.forceRemeasure()
            }
            return !blocked
        }
    }
}
