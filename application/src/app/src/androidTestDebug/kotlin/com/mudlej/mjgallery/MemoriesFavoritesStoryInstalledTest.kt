package com.mudlej.mjgallery

import android.Manifest
import android.app.Activity
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Color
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
class MemoriesFavoritesStoryInstalledTest {
    @get:Rule val mediaManagement = MediaManagementGrantRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private val uris = mutableListOf<Uri>()

    @After fun cleanUp() {
        resumed().forEach { activity -> instrumentation.runOnMainSync { activity.finish() } }
        uris.forEach { context.contentResolver.delete(it, null, null) }
    }

    @Test fun thePlayButtonOnTheFavoritesCardOpensTheFavoritesStory() {
        (if (Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        else listOf(Manifest.permission.READ_EXTERNAL_STORAGE))
            .forEach { instrumentation.uiAutomation.grantRuntimePermission(context.packageName, it) }
        val prefix = "MJFavoriteStory-${System.nanoTime()}"
        val bitmap = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.MAGENTA) }
        repeat(3) { index ->
            val uri = context.contentResolver.insert(MediaStore.Images.Media.getContentUri("external_primary"), ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "$prefix-$index.png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/$prefix/")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            })!!
            uris += uri
            context.contentResolver.openOutputStream(uri)!!.use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            assertEquals(1, context.contentResolver.update(uri, ContentValues().apply {
                put(MediaStore.Images.Media.IS_PENDING, 0)
                put(MediaStore.MediaColumns.IS_FAVORITE, 1)
            }, null, null))
        }

        ActivityScenario.launch(MainActivity::class.java).use {
            root("Memories")
            val card = device.wait(Until.findObject(By.descStartsWith("Favorites, ")), 20_000)
            assertNotNull("The Favorites card must appear once the library has favorites", card)
            val count = Regex("Favorites, (\\d+) items?").find(card.contentDescription)!!.groupValues[1].toInt()
            assertTrue(count >= 3)
            device.findObject(By.desc("Play favorites")).click()

            assertTrue("The story must open", await { resumed().singleOrNull() is MemoryStoryActivity })
            assertNotNull(device.wait(Until.findObject(By.text("Favorites")), 5_000))
            assertNotNull(device.wait(Until.findObject(By.text("1 / $count")), 5_000))
            device.findObject(By.desc("Next")).click()
            assertNotNull(device.wait(Until.findObject(By.text("2 / $count")), 5_000))

            device.pressBack()
            assertTrue("Closing returns to Memories", await { resumed().singleOrNull() is MainActivity })
            assertNotNull(device.wait(Until.findObject(By.descStartsWith("Favorites, ")), 5_000))
        }
    }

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
}
