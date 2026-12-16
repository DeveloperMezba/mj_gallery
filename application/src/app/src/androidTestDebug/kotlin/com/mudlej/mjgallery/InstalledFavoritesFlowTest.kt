package com.mudlej.mjgallery

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import com.mudlej.mjgallery.design.R as DesignR
import com.mudlej.mjgallery.feature.browse.R as BrowseR
import com.mudlej.mjgallery.feature.viewer.R as ViewerR
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InstalledFavoritesFlowTest {
    @get:org.junit.Rule
    val mediaManagement = MediaManagementGrantRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private val add get() = context.getString(ViewerR.string.viewer_favorite_add)
    private val remove get() = context.getString(ViewerR.string.viewer_favorite_remove)

    @Test
    fun searchOpensFavoritesWhoseViewerReturnsToTheTileAndRemovingOneMovesOn() {
        assumeTrue(Build.VERSION.SDK_INT >= 31)
        grantImageAccess()
        val token = System.nanoTime().toString().takeLast(9)
        val path = "Pictures/Fav$token/"
        val names = listOf("fav$token-a.png", "fav$token-b.png", "fav$token-c.png")
        val uris = names.mapIndexed { index, name -> insertImage(path, name, 0xff224466.toInt() + index * 0x1020) }
        try {
            uris.take(2).forEach { setFavorite(it, true) }
            ActivityScenario.launch(MainActivity::class.java).use {
                tap(By.text(context.getString(DesignR.string.design_nav_timeline)), "Timeline root")
                openSearch()
                tap(By.res("search-favorites"), "Favorites chip")
                await(By.res("favorites-grid"), "Favorites grid")
                inGrid(By.descContains(names[0]), "the first favorite")
                inGrid(By.descContains(names[1]), "the second favorite")
                assertTrue("A plain item showed in Favorites", device.findObject(By.descContains(names[2])) == null)

                tapInGrid(By.descContains(names[0]), "the first favorite")
                await(By.res("media-viewer"), "viewer over Favorites")
                await(By.desc(remove), "the filled heart")
                device.pressBack()
                assertTrue("The viewer did not close", device.wait(Until.gone(By.res("media-viewer")), DEADLINE))
                inGrid(By.descContains(names[0]), "the first favorite after the viewer")

                tapInGrid(By.descContains(names[1]), "the second favorite")
                await(By.res("media-viewer"), "viewer on the second favorite")
                await(By.textContains(names[1]), "the second favorite's title")
                tap(By.desc(remove), "the filled heart")
                awaitFavorite(uris[1], false)
                assertTrue("The viewer did not move on from the removed favorite",
                    device.wait(Until.gone(By.textContains(names[1])), DEADLINE))
                device.pressBack()
                assertTrue("The viewer did not close", device.wait(Until.gone(By.res("media-viewer")), DEADLINE))
                assertTrue("The removed favorite stayed in Favorites", device.wait(Until.gone(By.descContains(names[1])), DEADLINE))
                inGrid(By.descContains(names[0]), "the remaining favorite")
            }
        } finally {
            uris.forEach { runCatching { setFavorite(it, false) }; context.contentResolver.delete(it, null, null) }
        }
    }

    @Test
    fun theTimelineViewerHeartAddsAndRemovesAFavorite() {
        assumeTrue(Build.VERSION.SDK_INT >= 31)
        grantImageAccess()
        val token = System.nanoTime().toString().takeLast(9)
        val name = "heart$token.png"
        val uri = insertImage("Pictures/Heart$token/", name, 0xff883355.toInt())
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                tap(By.text(context.getString(DesignR.string.design_nav_timeline)), "Timeline root")
                tap(By.descContains(name), "the new photo")
                await(By.res("media-viewer"), "viewer")
                tap(By.desc(add), "the empty heart")
                awaitFavorite(uri, true)
                await(By.desc(remove), "the filled heart")
                device.wait(Until.findObject(By.text(context.getString(BrowseR.string.browse_favorites_added))), 2_000)
                tap(By.desc(remove), "the filled heart")
                awaitFavorite(uri, false)
                await(By.desc(add), "the empty heart again")
                device.pressBack()
            }
        } finally {
            runCatching { setFavorite(uri, false) }
            context.contentResolver.delete(uri, null, null)
        }
    }

    private fun awaitFavorite(uri: Uri, expected: Boolean) {
        val deadline = SystemClock.uptimeMillis() + DEADLINE
        while (SystemClock.uptimeMillis() < deadline) {
            if (isFavorite(uri) == expected) return
            SystemClock.sleep(100)
        }
        assertEquals("MediaStore favorite flag", expected, isFavorite(uri))
    }

    private fun isFavorite(uri: Uri): Boolean = context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.IS_FAVORITE),
        null, null, null)!!.use { it.moveToFirst() && it.getInt(0) == 1 }

    private fun setFavorite(uri: Uri, favorite: Boolean) {
        context.contentResolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_FAVORITE, if (favorite) 1 else 0) },
            null, null)
    }

    private fun await(selector: BySelector, what: String): UiObject2 =
        device.wait(Until.findObject(selector), DEADLINE) ?: run {
            device.dumpWindowHierarchy(System.out)
            throw AssertionError("$what was not shown")
        }

    private fun tap(selector: BySelector, what: String) {
        repeat(5) {
            try {
                await(selector, what).click()
                return
            } catch (_: StaleObjectException) {
                device.waitForIdle()
            }
        }
        throw AssertionError("$what kept changing under the tap")
    }

    private fun openSearch() {
        repeat(3) {
            tap(By.desc(context.getString(BrowseR.string.browse_search)), "search action")
            if (device.wait(Until.hasObject(By.res("library-search")), 3_000)) return
        }
        throw AssertionError("Search did not open")
    }

    private fun inGrid(selector: BySelector, what: String): UiObject2 {
        val deadline = SystemClock.uptimeMillis() + DEADLINE
        while (SystemClock.uptimeMillis() < deadline) {
            try {
                device.findObject(By.res("favorites-grid"))?.findObject(selector)?.let { return it }
            } catch (_: StaleObjectException) { }
            SystemClock.sleep(50)
        }
        device.dumpWindowHierarchy(System.out)
        throw AssertionError("$what was not in Favorites")
    }

    private fun tapInGrid(selector: BySelector, what: String) {
        repeat(5) {
            try {
                inGrid(selector, what).click()
                return
            } catch (_: StaleObjectException) {
                device.waitForIdle()
            }
        }
        throw AssertionError("$what kept changing under the tap")
    }

    private fun insertImage(path: String, name: String, color: Int): Uri {
        val uri = requireNotNull(context.contentResolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, path)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }))
        try {
            context.contentResolver.openOutputStream(uri, "w").use { stream ->
                val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
                try {
                    bitmap.eraseColor(color)
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, requireNotNull(stream)))
                } finally {
                    bitmap.recycle()
                }
            }
            context.contentResolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            return uri
        } catch (failure: Throwable) {
            context.contentResolver.delete(uri, null, null)
            throw failure
        }
    }

    private fun grantImageAccess() {
        val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
        if (context.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, permission)
        }
    }

    private companion object {
        const val DEADLINE = 10_000L
    }
}
