package com.mudlej.mjgallery

import android.Manifest
import android.app.Activity
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MemoryStoryZoomInstalledTest {
    @get:Rule val mediaManagement = MediaManagementGrantRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private val uris = mutableListOf<Uri>()

    @After fun cleanUp() {
        resumed().forEach { activity -> instrumentation.runOnMainSync { activity.finish() } }
        uris.forEach { context.contentResolver.delete(it, null, null) }
    }

    @Test fun pinchingAPlayingStoryPhotoPausesItHidesTheControlsAndPinchingBackResumes() {
        (if (Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        else listOf(Manifest.permission.READ_EXTERNAL_STORAGE))
            .forEach { instrumentation.uiAutomation.grantRuntimePermission(context.packageName, it) }
        seed()

        ActivityScenario.launch(MainActivity::class.java).use {
            root("Memories")
            val card = device.wait(Until.findObject(By.descStartsWith("Favorites, ")), 20_000)
            assertNotNull("The Favorites card must appear once the library has favorites", card)
            val count = Regex("Favorites, (\\d+) items?").find(card.contentDescription)!!.groupValues[1].toInt()
            device.findObject(By.desc("Play favorites")).click()
            assertTrue("The story must open", await { resumed().singleOrNull() is MemoryStoryActivity })
            assertTrue(await { shown(By.text("1 / $count")) })
            assertTrue(await { shown(By.desc("Pause")) })

            stage().pinchOpen(0.8f, 1_500)
            assertTrue("Zooming hides the controls", await { !shown(By.desc("Next")) })
            val bounds = stage().visibleBounds
            device.click(bounds.right - bounds.width() / 10, bounds.centerY())
            device.click(bounds.left + bounds.width() / 10, bounds.centerY())
            SystemClock.sleep(7_000)
            assertTrue("A zoomed photo stays open", resumed().singleOrNull() is MemoryStoryActivity)

            stage().pinchClose(1f, 1_500)
            assertTrue("Fitting again brings the controls back", await { shown(By.desc("Next")) })
            assertTrue("Neither the taps nor the time spent zoomed stepped the story", shown(By.text("1 / $count")))
            assertTrue("The story plays on", shown(By.desc("Pause")))
            assertTrue("The rest of the time runs out", await { shown(By.text("2 / $count")) })
        }
    }

    private fun seed() {
        val prefix = "MJStoryZoom-${System.nanoTime()}"
        val bitmap = Bitmap.createBitmap(1600, 1600, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
            val paint = Paint().apply { color = Color.BLUE }
            val canvas = Canvas(this)
            for (step in 0 until 1600 step 100) {
                canvas.drawRect(step.toFloat(), 0f, step + 8f, 1600f, paint)
                canvas.drawRect(0f, step.toFloat(), 1600f, step + 8f, paint)
            }
        }
        repeat(2) { index ->
            val uri = context.contentResolver.insert(MediaStore.Images.Media.getContentUri("external_primary"), ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "$prefix-$index.png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/$prefix/")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.DATE_TAKEN, OLD_CAPTURE + index * 60_000L)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            })!!
            uris += uri
            context.contentResolver.openOutputStream(uri)!!.use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            assertEquals(1, context.contentResolver.update(uri, ContentValues().apply {
                put(MediaStore.Images.Media.IS_PENDING, 0)
                put(MediaStore.MediaColumns.IS_FAVORITE, 1)
            }, null, null))
        }
        bitmap.recycle()
    }

    private fun shown(selector: BySelector): Boolean {
        instrumentation.uiAutomation.clearCache()
        return device.findObject(selector) != null
    }

    private fun stage() = requireNotNull(device.findObject(By.res("android:id/content")))

    private fun root(label: String) {
        repeat(6) {
            instrumentation.uiAutomation.clearCache()
            val node = device.wait(Until.findObjects(By.text(label)), 2_000)?.maxByOrNull { it.visibleBounds.bottom }
            if (node != null) {
                node.click()
                return
            }
            device.pressBack()
        }
        error("Missing root $label")
    }

    private fun resumed(): Collection<Activity> {
        var activities: Collection<Activity> = emptyList()
        instrumentation.runOnMainSync {
            activities = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
        }
        return activities
    }

    private fun await(condition: () -> Boolean): Boolean {
        val deadline = SystemClock.uptimeMillis() + 8_000
        while (SystemClock.uptimeMillis() < deadline) {
            if (condition()) return true
            SystemClock.sleep(50)
        }
        return condition()
    }

    private companion object {
        const val OLD_CAPTURE = 978_350_400_000L
    }
}
