package com.mudlej.mjgallery

import com.mudlej.mjgallery.preferences.AppToggle
import com.mudlej.mjgallery.preferences.DoubleTapZoom
import com.mudlej.mjgallery.preferences.PreferenceLoadState
import com.mudlej.mjgallery.preferences.PreferenceStore
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import android.Manifest
import android.content.ContentValues
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ViewerSwipeCloseInstalledTest {
    @get:org.junit.Rule
    val mediaManagement = MediaManagementGrantRule()

    @Test fun swipingDownAFittedPhotoClosesTheViewerButNotAShortDragAZoomedPhotoOrAPinch() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val resolver = context.contentResolver
        val device = UiDevice.getInstance(instrumentation)
        val timeout = Configurator.getInstance().waitForIdleTimeout
        Configurator.getInstance().waitForIdleTimeout = 0
        val uris = mutableListOf<Uri>()
        val prefix = "mj-swipe-${System.nanoTime()}"
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName,
            if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE)
        fun zoom(): String? {
            instrumentation.uiAutomation.dropCachedTree()
            fun find(node: android.view.accessibility.AccessibilityNodeInfo?): String? {
                if (node == null) return null
                if (node.contentDescription?.contains(prefix) == true && node.stateDescription != null) {
                    return node.contentDescription.toString() + "|" + node.stateDescription
                }
                return (0 until node.childCount).firstNotNullOfOrNull { find(node.getChild(it)) }
            }
            return instrumentation.uiAutomation.windows.firstNotNullOfOrNull { find(it.root) }
                ?: find(instrumentation.uiAutomation.rootInActiveWindow)
        }
        fun imageBounds(): android.graphics.Rect {
            instrumentation.uiAutomation.dropCachedTree()
            fun find(node: android.view.accessibility.AccessibilityNodeInfo?): android.view.accessibility.AccessibilityNodeInfo? {
                if (node == null) return null
                if (node.contentDescription?.contains(prefix) == true && node.stateDescription != null) return node
                return (0 until node.childCount).firstNotNullOfOrNull { find(node.getChild(it)) }
            }
            val node = checkNotNull(instrumentation.uiAutomation.windows.firstNotNullOfOrNull { find(it.root) })
            return android.graphics.Rect().also(node::getBoundsInScreen)
        }
        fun pixel(x: Int, y: Int): Int {
            val shot = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
            try { return shot.getPixel(x, y) } finally { shot.recycle() }
        }
        fun awaitZoom(changedFrom: String?): String {
            val deadline = SystemClock.uptimeMillis() + 3000
            var value = zoom()
            while ((value == null || value == changedFrom) && SystemClock.uptimeMillis() < deadline) {
                SystemClock.sleep(16)
                value = zoom()
            }
            return checkNotNull(value) { "The photo must expose its zoom state" }
        }
        fun doubleTap() = instrumentation.runOnMainSync {
            val view = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<ViewerActivity>().single().window.decorView
            val start = SystemClock.uptimeMillis()
            repeat(2) { tap ->
                val down = start + tap * 100
                for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                    val event = MotionEvent.obtain(down, down + if (action == MotionEvent.ACTION_UP) 20 else 0,
                        action, view.width / 2f, view.height / 2f, 0)
                    event.source = InputDevice.SOURCE_TOUCHSCREEN
                    try { assertTrue(view.dispatchTouchEvent(event)) } finally { event.recycle() }
                }
            }
        }
        fun resetZoom() {
            val label = context.getString(com.mudlej.mjgallery.media.R.string.media_zoom_reset)
            instrumentation.uiAutomation.dropCachedTree()
            fun find(node: android.view.accessibility.AccessibilityNodeInfo?): android.view.accessibility.AccessibilityNodeInfo? {
                if (node == null) return null
                if (node.contentDescription?.contains(prefix) == true && node.stateDescription != null) return node
                return (0 until node.childCount).firstNotNullOfOrNull { find(node.getChild(it)) }
            }
            val node = checkNotNull(instrumentation.uiAutomation.windows.firstNotNullOfOrNull { find(it.root) })
            val action = checkNotNull(node.actionList.firstOrNull { it.label == label })
            assertTrue(node.performAction(action.id))
        }
        fun awaitFitted(fitted: String) {
            val deadline = SystemClock.uptimeMillis() + 3000
            while (zoom() != fitted && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(16)
            assertEquals("The photo is back at fit size", fitted, zoom())
            SystemClock.sleep(500)
        }
        fun stillOpen(): Boolean {
            SystemClock.sleep(600)
            return device.hasObject(By.res("media-viewer"))
        }
        val x = device.displayWidth / 2
        val y = device.displayHeight / 3
        try {
            repeat(3) { index ->
                val uri = requireNotNull(resolver.insert(MediaStore.Images.Media.getContentUri("external_primary"), ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "$prefix-$index.png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/MJSwipeTest/")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.DATE_TAKEN, System.currentTimeMillis() + (3 - index) * 1000)
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }))
                uris += uri
                val bitmap = Bitmap.createBitmap(1440, if (index == 1) 2160 else 960, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(BLUE)
                android.graphics.Canvas(bitmap).drawRect(0f, bitmap.height / 2f, bitmap.width.toFloat(), bitmap.height.toFloat(),
                    android.graphics.Paint().apply { color = ORANGE })
                resolver.openOutputStream(uri, "w").use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, requireNotNull(it))) }
                bitmap.recycle()
                assertEquals(1, resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null))
            }
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                val store = AtomicReference<PreferenceStore>()
                scenario.onActivity { store.set(it.preferenceStore) }
                val original = runBlocking {
                    (store.get().state.first { it !is PreferenceLoadState.Loading } as PreferenceLoadState.Ready).preferences
                }
                runBlocking { store.get().updateDoubleTapZoom(false, DoubleTapZoom.X2) }
                try {
                    device.wait(Until.findObject(By.text("Timeline")), 5_000)?.click()
                    val tile = device.wait(Until.findObject(By.descContains("$prefix-1.png")), 10_000)
                    assertNotNull("Seed photo must reach the Timeline", tile)
                    tile!!.click()
                    assertTrue(device.wait(Until.hasObject(By.res("media-viewer")), 5_000))
                    val fitted = awaitZoom(null)
                    assertTrue(fitted.contains("$prefix-1.png"))

                    val resting = imageBounds()
                    device.swipe(x, y, x, y + 40, 20)
                    assertTrue("A short slow drag keeps the viewer open", stillOpen())
                    assertEquals("A short slow drag springs back to where the photo was", resting, imageBounds())

                    device.swipe(device.displayWidth * 3 / 4, y, device.displayWidth / 4, y + device.displayHeight / 20, 12)
                    assertTrue("A mostly sideways swipe pages", stillOpen())
                    val paged = awaitZoom(fitted)
                    assertFalse(paged.contains("$prefix-1.png"))
                    device.swipe(device.displayWidth / 4, y, device.displayWidth * 3 / 4, y, 12)
                    awaitFitted(fitted)
                    val back = fitted

                    doubleTap()
                    val zoomed = awaitZoom(back)
                    assertNotEquals(back, zoomed)
                    SystemClock.sleep(500)
                    val fitHeight = minOf(device.displayWidth * 2160 / 1440, device.displayHeight)
                    val probeY = (device.displayHeight / 2 + fitHeight) / 2
                    assertEquals("The zoomed photo shows its lower half below the middle", ORANGE, pixel(x, probeY))
                    device.swipe(x, y, x, y + device.displayHeight / 3, 30)
                    assertTrue("A zoomed photo pans instead of closing", stillOpen())
                    assertEquals("Dragging a zoomed photo down pans it to its upper half", BLUE, pixel(x, probeY))
                    resetZoom()
                    awaitFitted(back)

                    device.findObject(By.descContains("$prefix-1.png")).pinchOpen(0.4f)
                    assertTrue("A pinch zooms instead of closing", stillOpen())
                    assertNotEquals(back, zoom())
                    resetZoom()
                    awaitFitted(back)

                    val closeDrag = (160 * context.resources.displayMetrics.density).toInt()
                    val closeStart = ((device.displayHeight - closeDrag) / 2).coerceAtLeast(1)
                    device.swipe(x, closeStart, x, closeStart + closeDrag, 30)
                    assertTrue("A 160 dp drag down closes the viewer", device.wait(Until.gone(By.res("media-viewer")), 3_000))
                    assertNotNull("Closing returns to the photo in the grid",
                        device.wait(Until.findObject(By.descContains("$prefix-1.png")), 5_000))
                } finally {
                    runBlocking { store.get().updateDoubleTapZoom(original.isOn(AppToggle.DOUBLE_TAP_STEPS), original.doubleTapZoom) }
                }
            }
        } finally {
            device.pressBack()
            uris.forEach { resolver.delete(it, null, null) }
            Configurator.getInstance().waitForIdleTimeout = timeout
        }
    }

    private companion object {
        const val BLUE = 0xff2979cc.toInt()
        const val ORANGE = 0xffcf6535.toInt()
    }
}
