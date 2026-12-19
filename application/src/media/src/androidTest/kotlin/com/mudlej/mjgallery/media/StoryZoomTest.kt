package com.mudlej.mjgallery.media

import android.graphics.Bitmap
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil3.ImageLoader
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import com.mudlej.mjgallery.domain.media.MediaKey
import com.mudlej.mjgallery.domain.media.MediaKind
import com.mudlej.mjgallery.domain.media.MediaTile
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StoryZoomTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var loader: ImageLoader
    private lateinit var pixels: Bitmap
    private lateinit var images: ViewerImages
    private lateinit var frame: CoilViewerFrame
    private val zoomed = CopyOnWriteArrayList<Boolean>()

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        loader = createPreviewImageLoader(context, isLowRamDevice = false)
        pixels = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        pixels.eraseColor(android.graphics.Color.GREEN)
        val bytes = ByteArrayOutputStream().also { pixels.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val source = MediaTile(
            MediaKey.create("external_primary", MediaKind.IMAGE, 1).getOrNull()!!,
            "photo.png", "image/png", 200, 100, 0, 1, 1, 1, bytes.size.toLong(),
        )
        val request = ImageRequest.Builder(context)
            .data(bytes)
            .memoryCacheKey(CACHE_KEY)
            .allowHardware(false)
            .build()
        val decoded = (runBlocking { loader.execute(request) } as SuccessResult).image
        loader.memoryCache?.set(MemoryCache.Key(CACHE_KEY), MemoryCache.Value(decoded))
        val authority = PreviewTestAuthority().apply { recorded = true }
        frame = CoilViewerFrame(source, decoded, request, authority, authority.permit)
        images = ViewerImages(context, loader, authority, VideoPosterFrames(context))
    }

    @After
    fun tearDown() {
        if (::loader.isInitialized) loader.shutdown()
        if (::pixels.isInitialized) pixels.recycle()
    }

    @Test
    fun aSingleTapAtRestReachesTheParentUnconsumed() {
        val events = show()
        compose.onNodeWithTag(ROOT).performTouchInput { click(center) }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(1, events.taps.get())
            assertEquals(0, events.drags.get())
            assertTrue(zoomed.none { it })
        }
    }

    @Test
    fun aVerticalSwipeAtRestReachesTheParentUnconsumed() {
        val events = show()
        compose.onNodeWithTag(ROOT).performTouchInput {
            down(center)
            moveBy(Offset(0f, 100f), 50)
            moveBy(Offset(0f, 200f), 50)
            up()
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(0, events.taps.get())
            assertEquals(1, events.drags.get())
            assertTrue(zoomed.none { it })
        }
    }

    @Test
    fun aDoubleTapDoesNotZoom() {
        show()
        compose.onNodeWithTag(ROOT).performTouchInput { doubleClick(center) }
        compose.waitForIdle()
        compose.runOnIdle { assertTrue(zoomed.none { it }) }
    }

    @Test
    fun aDoubleTapThenVerticalDragDoesNotZoom() {
        val events = show()
        compose.onNodeWithTag(ROOT).performTouchInput {
            click(center)
            advanceEventTime(80)
            down(center)
            moveBy(Offset(0f, 60f), 40)
            moveBy(Offset(0f, 120f), 40)
            moveBy(Offset(0f, 120f), 40)
            up()
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(1, events.taps.get())
            assertEquals(1, events.drags.get())
            assertTrue(zoomed.none { it })
        }
    }

    @Test
    fun pinchingOutZoomsOneFingerPansWithoutLeavingZoomAndPinchingBackFits() {
        val events = show()
        val root = compose.onNodeWithTag(ROOT)
        root.performTouchInput {
            pinch(
                center - Offset(40f, 0f), center - Offset(320f, 0f),
                center + Offset(40f, 0f), center + Offset(320f, 0f),
            )
        }
        compose.waitUntil(5_000) { zoomed.lastOrNull() == true }
        compose.waitForIdle()
        events.taps.set(0)
        events.drags.set(0)
        root.performTouchInput {
            down(center)
            moveBy(Offset(0f, 120f), 50)
            moveBy(Offset(0f, 120f), 50)
            up()
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(0, events.taps.get())
            assertEquals(0, events.drags.get())
            assertTrue(zoomed.last())
        }
        root.performTouchInput {
            pinch(
                center - Offset(320f, 0f), center - Offset(40f, 0f),
                center + Offset(320f, 0f), center + Offset(40f, 0f),
            )
        }
        compose.waitUntil(5_000) { zoomed.lastOrNull() == false }
    }

    private fun show(): ParentEvents {
        val events = ParentEvents()
        compose.setContent {
            Box(Modifier.fillMaxSize().testTag(ROOT).record(events)) {
                StoryStill(Modifier.fillMaxSize()) { zoomed += it }
            }
        }
        compose.waitForIdle()
        return events
    }

    @Composable
    private fun StoryStill(modifier: Modifier, onZoomed: (Boolean) -> Unit) {
        images.StoryStill(frame, modifier, onZoomed)
    }

    private class ParentEvents {
        val taps = AtomicInteger(0)
        val drags = AtomicInteger(0)
    }

    private fun Modifier.record(events: ParentEvents) = pointerInput(events) {
        awaitEachGesture {
            val down = awaitFirstDown(pass = PointerEventPass.Initial)
            if (zoomed.lastOrNull() == true) return@awaitEachGesture
            var dragging = false
            var multi = false
            while (true) {
                val changes = awaitPointerEvent(PointerEventPass.Initial).changes
                if (changes.count { it.pressed } > 1) multi = true
                val change = changes.firstOrNull { it.id == down.id } ?: break
                val delta = change.position - down.position
                if (!dragging && !multi && delta.getDistance() > viewConfiguration.touchSlop && abs(delta.y) > abs(delta.x)) {
                    dragging = true
                }
                if (dragging) change.consume()
                if (!change.pressed) {
                    if (!multi) if (dragging) events.drags.incrementAndGet() else events.taps.incrementAndGet()
                    break
                }
            }
        }
    }

    private companion object {
        const val ROOT = "story-zoom-root"
        const val CACHE_KEY = "story-zoom-test"
    }
}
