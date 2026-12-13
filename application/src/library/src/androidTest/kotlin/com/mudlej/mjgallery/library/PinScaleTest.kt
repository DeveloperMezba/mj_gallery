package com.mudlej.mjgallery.library

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.test.core.app.ApplicationProvider
import com.mudlej.mjgallery.domain.media.AlbumId
import com.mudlej.mjgallery.domain.media.FolderId
import com.mudlej.mjgallery.domain.media.MediaKind
import com.mudlej.mjgallery.domain.media.PinScope
import com.mudlej.mjgallery.library.db.LibraryDatabase
import com.mudlej.mjgallery.library.db.PINNED_ROWS
import com.mudlej.mjgallery.library.db.PinScopeKind
import com.mudlej.mjgallery.library.db.ReconcileState
import com.mudlej.mjgallery.library.db.VolumeCheckpointEntity
import com.mudlej.mjgallery.library.db.buildLibraryDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PinScaleTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val name = "pin-scale.db"
    private val volume = "external_primary"

    @After fun delete() { context.deleteDatabase(name) }

    @Test fun pinsStayShortOnAHundredThousandItems(): Unit = runBlocking {
        context.deleteDatabase(name)
        val database = buildLibraryDatabase(context, name)
        try {
            publish(database)
            val pins = RoomPins(database)
            val timelineKeys = (1..PINNED).map { key(volume, MediaKind.IMAGE, it * 487L) }
            val folder = "Pictures/A7/"
            val folderKeys = (1..COUNT).filter { it % FOLDERS == 7 }.take(PINNED).map { key(volume, MediaKind.IMAGE, it.toLong()) }
            val emptyLookupMillis = median { assertTrue(pins.pinnedAmong(timelineKeys + folderKeys).isEmpty()) }

            val pinMillis = timedNanos { assertEquals(PINNED, pins.pin(PinScope.Timeline, timelineKeys)) } / 1e6
            assertEquals(PINNED, pins.pin(PinScope.Directory(volume, folder), folderKeys))
            repeat(ALBUM_PINS) { pins.pinAlbum(AlbumId(volume, "Pictures/A$it/")) }
            repeat(ALBUM_PINS) { pins.pinFolder(FolderId(volume, "Pictures/A$it/")) }

            val timelineStripMillis = median {
                assertEquals(PINNED, pins.observeStrip(PinScope.Timeline).first().getOrNull()!!.size)
            }
            val folderStripMillis = median {
                assertEquals(PINNED, pins.observeStrip(PinScope.Directory(volume, folder)).first().getOrNull()!!.size)
            }
            val selection = (1..SELECTION).map { key(volume, MediaKind.IMAGE, it.toLong()) }
            val pinnedAmongMillis = median { pins.pinnedAmong(selection) }
            val pinnedInMillis = median { pins.pinnedIn(PinScope.Timeline, selection) }
            val pinnedFoldersMillis = median { pins.observePinnedFolders(FolderId(volume, "Pictures/")).first() }
            val pruneMillis = median { pins.prune() }
            val unpinMillis = timedNanos { assertEquals(PINNED, pins.unpin(PinScope.Timeline, timelineKeys)) } / 1e6

            val plan = database.plan(SimpleSQLiteQuery(PINNED_ROWS, arrayOf<Any>(PinScopeKind.TIMELINE.name, "", "")))
            Log.i(TAG, "items=$COUNT pins=$PINNED emptyLookup=${emptyLookupMillis}ms pin=${pinMillis}ms " +
                "timelineStrip=${timelineStripMillis}ms folderStrip=${folderStripMillis}ms pinnedAmong$SELECTION=${pinnedAmongMillis}ms " +
                "pinnedIn$SELECTION=${pinnedInMillis}ms pinnedFolders=${pinnedFoldersMillis}ms prune=${pruneMillis}ms unpin=${unpinMillis}ms")
            Log.i(TAG, "plan strip=$plan")
            assertTrue("$plan", plan.none { it == "SCAN m" || it.startsWith("SCAN m ") || "AUTOMATIC" in it })
            assertTrue("empty lookup $emptyLookupMillis", emptyLookupMillis < 5.0)
            assertTrue("strip $timelineStripMillis", timelineStripMillis < STRIP_LIMIT_MILLIS)
            assertTrue("folder strip $folderStripMillis", folderStripMillis < STRIP_LIMIT_MILLIS)
            assertTrue("pinned among $pinnedAmongMillis", pinnedAmongMillis < LOOKUP_LIMIT_MILLIS)
            assertTrue("pinned in $pinnedInMillis", pinnedInMillis < LOOKUP_LIMIT_MILLIS)
            assertTrue("pin $pinMillis", pinMillis < WRITE_LIMIT_MILLIS)
            assertTrue("unpin $unpinMillis", unpinMillis < WRITE_LIMIT_MILLIS)
        } finally { database.close() }
    }

    private suspend fun median(block: suspend () -> Unit): Double {
        repeat(2) { block() }
        val samples = (1..RUNS).map { timedNanos { block() } / 1e6 }
        return samples.sorted()[samples.size / 2]
    }

    private inline fun timedNanos(block: () -> Unit): Long {
        val start = SystemClock.elapsedRealtimeNanos()
        block()
        return SystemClock.elapsedRealtimeNanos() - start
    }

    private suspend fun publish(database: LibraryDatabase) {
        val dao = database.libraryDao()
        val epoch = dao.beginScopeReplacement(FULL_ACCESS)
        database.openHelper.writableDatabase.execSQL("""
            WITH RECURSIVE n(value) AS (SELECT 1 UNION ALL SELECT value + 1 FROM n WHERE value < $COUNT)
            INSERT INTO reconcile_staging (runId, volumeName, kind, mediaStoreId, relativePath, displayName, mimeType, width,
                height, durationMillis, timelineInstant, dateAdded, generationModified, size, isPending, isTrashed,
                candidateAccessEpoch, seenInFinalFence, nameSortKey, displayNameSearch)
            SELECT 'seed', '$volume', 'IMAGE', value,
                CASE WHEN value % 10 = 0 THEN 'DCIM/Camera/' ELSE 'Pictures/A' || (value % $FOLDERS) || '/' END,
                'IMG_' || value || '.jpg', 'image/jpeg', 1, 1, 0, 1600000000000 + value * 60000,
                value, 1, value, 0, 0, $epoch, 0, '1img_0' || length(value) || value || '.jpg', 'img_' || value || '.jpg'
            FROM n
        """.trimIndent())
        assertTrue(dao.publishSnapshot("seed", epoch, listOf(VolumeCheckpointEntity(volume, "v1", 1, true, ReconcileState.READY, epoch))))
    }

    private companion object {
        const val TAG = "MJPinScale"
        const val COUNT = 100_000
        const val FOLDERS = 200
        const val PINNED = 200
        const val ALBUM_PINS = 50
        const val SELECTION = 10_000
        const val RUNS = 9
        const val STRIP_LIMIT_MILLIS = 50.0
        const val LOOKUP_LIMIT_MILLIS = 150.0
        const val WRITE_LIMIT_MILLIS = 500.0
    }
}
