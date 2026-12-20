package com.mudlej.mjgallery.media

import android.content.ContentUris
import android.content.ContentValues
import android.graphics.Bitmap
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil3.request.SuccessResult
import coil3.toBitmap
import com.mudlej.mjgallery.domain.media.MediaKey
import com.mudlej.mjgallery.domain.media.MediaKind
import com.mudlej.mjgallery.domain.media.MediaTile
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VideoPosterFramesTest {
    @Test fun exactPosterBitmapNeverRecyclesTheBitmapItReturns() {
        for (config in listOf(Bitmap.Config.RGB_565, Bitmap.Config.ARGB_8888)) {
            for ((width, height) in listOf(108 to 192, 54 to 96)) {
                val source = Bitmap.createBitmap(108, 192, config)
                val result = exactPosterBitmap(source, width, height)
                assertFalse("$config ${width}x$height", result.isRecycled)
                assertEquals(Bitmap.Config.ARGB_8888, result.config)
                assertEquals(width to height, result.width to result.height)
                if (result !== source) assertTrue(source.isRecycled)
            }
        }
    }

    @Test fun gridTileAndViewerPosterShowTheSameChosenFrameInsteadOfTheBlackOpening() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val resolver = context.contentResolver
        val file = File(context.cacheDir, "mj-poster-${System.nanoTime()}.mp4")
        encodeBlackThenPattern(file)
        val uri = checkNotNull(resolver.insert(MediaStore.Video.Media.getContentUri("external_primary"), ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Movies/mj-poster-test/")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }))
        val authority = PreviewTestAuthority()
        val posters = VideoPosterFrames(context)
        val loader = createPreviewImageLoader(context, false,
            PreviewDiskCache(authority, PreviewPerformanceCounters(), posters))
        try {
            checkNotNull(resolver.openOutputStream(uri)).use { output -> file.inputStream().use { it.copyTo(output) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            val (generation, size) = checkNotNull(resolver.query(uri,
                arrayOf(MediaStore.MediaColumns.GENERATION_MODIFIED, MediaStore.MediaColumns.SIZE), null, null, null)).use {
                check(it.moveToFirst())
                it.getLong(0) to it.getLong(1)
            }
            val key = checkNotNull(MediaKey.create("external_primary", MediaKind.VIDEO, ContentUris.parseId(uri)).getOrNull())
            loader.diskCache?.clear()

            val tile = (loader.execute(PreviewSource(key, generation, size, 96).imageRequest(context) {}) as SuccessResult).image.toBitmap()
            val viewer = ViewerImages(context, loader, authority, posters)
                .prepare(MediaTile(key, file.name, "video/mp4", 128, 128, 12_000, 0, 0, generation, size), 256, 256)
            val poster = ((viewer.getOrNull() as CoilViewerFrame).image).toBitmap()
            val tileLuma = meanLuma(tile)
            val posterLuma = meanLuma(poster)
            assertTrue("The tile must not be the black opening: $tileLuma", tileLuma > 80)
            assertTrue("Viewer poster and tile must match: $tileLuma vs $posterLuma", kotlin.math.abs(tileLuma - posterLuma) < 20)
            assertEquals(3_000_000L, posters.known(key, generation, size))
            assertEquals(3_000_000L, VideoPosterFrames(context).frame(key, generation, size, uri, loader.diskCache, 64, 64, fill = true).micros)
        } finally {
            loader.diskCache?.clear()
            loader.shutdown()
            resolver.delete(uri, null, null)
            file.delete()
        }
    }

    private fun meanLuma(image: Bitmap): Double {
        val bitmap = if (image.config == Bitmap.Config.HARDWARE) image.copy(Bitmap.Config.ARGB_8888, false) else image
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return posterFrameScore(posterLumaGrid(bitmap.width, bitmap.height, pixels)).meanLuma
    }
}
