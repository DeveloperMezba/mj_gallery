package com.mudlej.mjgallery.media

import android.content.ContentUris
import android.content.ContentValues
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mudlej.mjgallery.domain.media.MediaKey
import com.mudlej.mjgallery.domain.media.MediaKind
import com.mudlej.mjgallery.domain.media.MediaTile
import java.io.File
import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ViewerVideoResumeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun rememberArrivingAfterTheVideoOpenedMovesToTheSavedPosition() = withVideo { tile ->
        assertEquals(6_000L, openThenRemember(tile, seekFirst = null))
    }

    @Test fun rememberArrivingAfterTheUserSeekedKeepsTheirPosition() = withVideo { tile ->
        assertEquals(2_000L, openThenRemember(tile, seekFirst = 2_000L))
    }

    private fun openThenRemember(tile: MediaTile, seekFirst: Long?): Long {
        val store = File(context.cacheDir, "mj-resume-${System.nanoTime()}")
        DurableVideoPositions({ store }, Executor { it.run() }).apply { load(); put(tile.key, 6_000) }
        val held = ArrayList<Runnable>()
        val positions = VideoPositions(DurableVideoPositions({ store }, Executor { held += it }))
        lateinit var video: ViewerVideo
        try {
            instrumentation.runOnMainSync {
                video = ViewerVideo(context, positions)
                video.setForeground(true)
                video.select(tile)
                seekFirst?.let(video::seek)
                video.setResumePolicy(VideoResumePolicy.REMEMBER)
            }
            held.toList().forEach { it.run() }
            instrumentation.waitForIdleSync()
            var position = -1L
            instrumentation.runOnMainSync { video.sample(); position = video.state.value.positionMs }
            return position
        } finally {
            instrumentation.runOnMainSync { video.close() }
            store.delete()
        }
    }

    private fun withVideo(block: (MediaTile) -> Unit) {
        val resolver = context.contentResolver
        val file = File(context.cacheDir, "mj-resume-${System.nanoTime()}.mp4")
        encodeBlackThenPattern(file)
        val uri = checkNotNull(resolver.insert(MediaStore.Video.Media.getContentUri("external_primary"), ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Movies/mj-resume-test/")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }))
        try {
            checkNotNull(resolver.openOutputStream(uri)).use { output -> file.inputStream().use { it.copyTo(output) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            val (generation, size) = checkNotNull(resolver.query(uri,
                arrayOf(MediaStore.MediaColumns.GENERATION_MODIFIED, MediaStore.MediaColumns.SIZE), null, null, null)).use {
                check(it.moveToFirst())
                it.getLong(0) to it.getLong(1)
            }
            val key = checkNotNull(MediaKey.create("external_primary", MediaKind.VIDEO, ContentUris.parseId(uri)).getOrNull())
            block(MediaTile(key, file.name, "video/mp4", 128, 128, 12_000, 0, 0, generation, size))
        } finally {
            resolver.delete(uri, null, null)
            file.delete()
        }
    }
}
