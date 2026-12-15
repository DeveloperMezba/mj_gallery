package com.mudlej.mjgallery

import android.Manifest
import android.content.ContentValues
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import com.mudlej.mjgallery.preferences.AppChoice
import com.mudlej.mjgallery.preferences.AppToggle
import com.mudlej.mjgallery.preferences.DoubleTapZoom
import com.mudlej.mjgallery.preferences.PreferenceLoadState
import com.mudlej.mjgallery.preferences.PreferenceStore
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

@RunWith(AndroidJUnit4::class)
class ViewerZoomStepsInstalledTest {
    @get:org.junit.Rule
    val mediaManagement = MediaManagementGrantRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private val prefix = "mj-zoom-${System.nanoTime()}"
    private val seedHeight = (SEED_WIDTH * SEED_FILL * maxOf(device.displayHeight, device.displayWidth) /
        minOf(device.displayHeight, device.displayWidth)).toInt()

    @Test fun doubleTapFillsTheScreenThenZoomsFurtherThenFitsAgainEvenAfterPanning() = withPhoto(SEED_WIDTH, seedHeight) {
        val fill = fillZoom(SEED_WIDTH, seedHeight)
        assertEquals(1f, zoom(), 0.06f)
        doubleTap()
        assertEquals("The first double-tap fills the screen", fill, awaitZoom { it > 1.01f }, 0.06f)
        doubleTap()
        assertEquals("The second double-tap zooms further by the chosen amount", fill * 2f, awaitZoom { it > fill + 0.1f }, 0.08f)
        val x = device.displayWidth / 2
        device.swipe(x - 200, device.displayHeight / 2, x + 200, device.displayHeight / 2 + 200, 20)
        SystemClock.sleep(500)
        doubleTap()
        assertEquals("A double-tap after panning fits the photo again", 1f, awaitZoom { it < 1.01f }, 0.06f)
    }

    @Test fun singleZoomGoesStraightToTheZoomLevelAndBack() = withPhoto(SEED_WIDTH, seedHeight, steps = false) {
        assertEquals(1f, zoom(), 0.06f)
        doubleTap()
        assertEquals("A single zoom goes straight to the chosen level", 2f, awaitZoom { it > 1.01f }, 0.06f)
        doubleTap()
        assertEquals("The next double-tap fits the photo again", 1f, awaitZoom { it < 1.01f }, 0.06f)
    }

    @Test fun singleZoomSetToFillScreenRemovesTheBarsAndBack() = withPhoto(SEED_WIDTH, seedHeight, steps = false, zoom = DoubleTapZoom.FILL) {
        val fill = fillZoom(SEED_WIDTH, seedHeight)
        assertEquals(1f, zoom(), 0.06f)
        doubleTap()
        assertEquals("Fill screen zooms just enough to remove the bars", fill, awaitZoom { it > 1.01f }, 0.06f)
        doubleTap()
        assertEquals("The next double-tap fits the photo again", 1f, awaitZoom { it < 1.01f }, 0.06f)
    }

    private fun fillZoom(width: Int, height: Int): Float {
        val viewport = imageNode().let { node -> android.graphics.Rect().also(node::getBoundsInScreen) }
        val fill = maxOf(viewport.width() / width.toFloat(), viewport.height() / height.toFloat()) /
            minOf(viewport.width() / width.toFloat(), viewport.height() / height.toFloat())
        assertTrue("The test photo leaves bars on this screen", fill > 1.25f)
        return fill
    }

    @Test fun setAsWallpaperOpensTheSystemWallpaperScreenForThePhoto() = withPhoto(SEED_WIDTH, seedHeight) {
        requireNotNull(device.wait(Until.findObject(By.desc("More options")), 3000)).click()
        val label = context.getString(com.mudlej.mjgallery.feature.viewer.R.string.viewer_wallpaper)
        requireNotNull(device.wait(Until.findObject(By.text(label)), 3000)).click()
        val opened = device.wait(Until.hasObject(By.pkg(java.util.regex.Pattern.compile(".*wallpaper.*"))), 10_000)
        assertTrue("The system wallpaper screen opens", opened)
        device.pressBack()
        assertTrue("Back returns to the photo", device.wait(Until.hasObject(By.res("media-viewer")), 5_000))
    }

    private fun withPhoto(width: Int, height: Int, steps: Boolean = true, zoom: DoubleTapZoom = DoubleTapZoom.X2, body: () -> Unit) {
        val resolver = context.contentResolver
        val timeout = Configurator.getInstance().waitForIdleTimeout
        Configurator.getInstance().waitForIdleTimeout = 0
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName,
            if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE)
        var uri: Uri? = null
        try {
            uri = requireNotNull(resolver.insert(MediaStore.Images.Media.getContentUri("external_primary"), ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "$prefix.png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/MJZoomTest/")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.DATE_TAKEN, System.currentTimeMillis() + 60_000)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }))
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(0xff2979cc.toInt())
            resolver.openOutputStream(uri, "w").use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, requireNotNull(it))) }
            bitmap.recycle()
            assertEquals(1, resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null))
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                val store = AtomicReference<PreferenceStore>()
                scenario.onActivity { store.set(it.preferenceStore) }
                val original = runBlocking {
                    (store.get().state.first { it !is PreferenceLoadState.Loading } as PreferenceLoadState.Ready).preferences
                }
                runBlocking {
                    store.get().updateToggle(AppToggle.DOUBLE_TAP_STEPS, steps)
                    store.get().updateChoice(AppChoice.DOUBLE_TAP_ZOOM, zoom)
                }
                try {
                    openAndRun(body)
                } finally {
                    runBlocking {
                        store.get().updateToggle(AppToggle.DOUBLE_TAP_STEPS, original.isOn(AppToggle.DOUBLE_TAP_STEPS))
                        store.get().updateChoice(AppChoice.DOUBLE_TAP_ZOOM, original.doubleTapZoom)
                    }
                }
            }
        } finally {
            device.pressBack()
            uri?.let { resolver.delete(it, null, null) }
            Configurator.getInstance().waitForIdleTimeout = timeout
        }
    }

    private fun openAndRun(body: () -> Unit) {
        device.wait(Until.findObject(By.text("Timeline")), 5_000)?.click()
        val tile = device.wait(Until.findObject(By.descContains("$prefix.png")), 10_000)
        assertNotNull("Seed photo must reach the Timeline", tile)
        tile!!.click()
        assertTrue(device.wait(Until.hasObject(By.res("media-viewer")), 5_000))
        awaitZoom { true }
        SystemClock.sleep(500)
        body()
    }

    private fun imageNode(): AccessibilityNodeInfo {
        instrumentation.uiAutomation.dropCachedTree()
        fun find(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            if (node == null) return null
            if (node.contentDescription?.contains(prefix) == true && node.stateDescription != null) return node
            return (0 until node.childCount).firstNotNullOfOrNull { find(node.getChild(it)) }
        }
        return checkNotNull(instrumentation.uiAutomation.windows.firstNotNullOfOrNull { find(it.root) }) {
            "The photo must expose its zoom state"
        }
    }

    private fun zoom(): Float = java.text.NumberFormat.getNumberInstance(java.util.Locale.ENGLISH)
        .parse(imageNode().stateDescription.toString().substringAfter("Zoom "))!!.toFloat()

    private fun awaitZoom(done: (Float) -> Boolean): Float {
        val deadline = SystemClock.uptimeMillis() + 3000
        var value = runCatching { zoom() }.getOrNull()
        while ((value == null || !done(value)) && SystemClock.uptimeMillis() < deadline) {
            SystemClock.sleep(16)
            value = runCatching { zoom() }.getOrNull()
        }
        SystemClock.sleep(400)
        return zoom()
    }

    private fun doubleTap() = instrumentation.runOnMainSync {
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

    private companion object {
        const val SEED_WIDTH = 1000
        const val SEED_FILL = 1.6f
    }
}
