package com.mudlej.mjgallery.library

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mudlej.mjgallery.domain.media.FolderId
import com.mudlej.mjgallery.domain.media.MediaAccessScope
import com.mudlej.mjgallery.domain.media.MediaGrant
import com.mudlej.mjgallery.domain.media.MediaKind
import com.mudlej.mjgallery.library.db.COLLECTION_PROJECTION_CALLBACK
import com.mudlej.mjgallery.library.db.LibraryDatabase
import com.mudlej.mjgallery.library.db.ReconcileStagingEntity
import com.mudlej.mjgallery.library.db.ReconcileState
import com.mudlej.mjgallery.library.db.VolumeCheckpointEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FolderPinsTest {
    private val volume = "external_primary"

    @Test fun pinnedFoldersLeaveThePagedListingAndFollowSequence() = runBlocking {
        val db = database()
        try {
            seed(db, listOf("DCIM/Camera/", "Pictures/A/", "Pictures/B/", "Pictures/B/C/"))
            val reader = RoomFolderReader(db, Dispatchers.IO)
            val pins = RoomPins(db)
            val pictures = FolderId(volume, "Pictures/")
            val b = FolderId(volume, "Pictures/B/")
            val c = FolderId(volume, "Pictures/B/C/")

            val before = reader.open(query("Pictures/")).getOrNull()!!
            assertEquals(listOf("A", "B"), before.initialItems.map { (it.entry as FolderEntry.Directory).id.name })
            val beforeB = before.initialItems.map { (it.entry as FolderEntry.Directory) }.first { it.id == b }

            pins.pinFolder(b)
            val after = reader.open(query("Pictures/")).getOrNull()!!
            val afterDirs = after.initialItems.map { it.entry }.filterIsInstance<FolderEntry.Directory>()
            assertFalse(afterDirs.any { it.id == b })
            assertEquals(listOf("A"), afterDirs.map { it.id.name })
            assertEquals(before.itemCount - 1, after.itemCount)
            assertEquals(beforeB.itemCount, requireNotNull(pins.observePinnedFolders(pictures).first().getOrNull()).single().itemCount)

            val pinned = requireNotNull(pins.observePinnedFolders(pictures).first().getOrNull())
            assertEquals(listOf(b), pinned.map { it.id })
            assertTrue(requireNotNull(pins.observePinnedFolders(FolderId(volume, "Pictures/B/")).first().getOrNull()).isEmpty())

            pins.unpinFolder(b)
            assertTrue(reader.open(query("Pictures/")).getOrNull()!!.initialItems
                .map { (it.entry as FolderEntry.Directory).id }.contains(b))
        } finally {
            db.close()
        }
    }

    @Test fun shortcutsAreReadInSequenceOrderAndRemoved() = runBlocking {
        val db = database()
        try {
            seed(db, listOf("DCIM/Camera/", "Pictures/A/", "Pictures/B/", "Pictures/B/C/"))
            val pins = RoomPins(db)
            val b = FolderId(volume, "Pictures/B/")
            val c = FolderId(volume, "Pictures/B/C/")

            assertTrue(requireNotNull(pins.observeShortcuts().first().getOrNull()).isEmpty())
            pins.addShortcut(c)
            pins.addShortcut(b)
            assertEquals(listOf(c, b), requireNotNull(pins.observeShortcuts().first().getOrNull()).map { it.id })
            assertTrue(pins.hasShortcut(c))

            pins.removeShortcut(c)
            assertEquals(listOf(b), requireNotNull(pins.observeShortcuts().first().getOrNull()).map { it.id })
            assertFalse(pins.hasShortcut(c))
        } finally {
            db.close()
        }
    }

    @Test fun identitiesAreScopedWithoutRequiringProjection() = runBlocking {
        val db = database()
        try {
            val pins = RoomPins(db)
            val a = FolderId(volume, "Pictures/A/")
            val nested = FolderId(volume, "Pictures/A/Nested/")
            val root = FolderId(volume, "Pictures/")
            pins.pinFolder(a)
            pins.pinFolder(nested)
            pins.pinFolder(root)
            pins.addShortcut(nested)
            assertEquals(listOf(root), pins.observeFolderPinIdentities(null).first().getOrNull())
            assertEquals(listOf(a), pins.observeFolderPinIdentities(root).first().getOrNull())
            assertEquals(listOf(nested), pins.observeFolderPinIdentities(a).first().getOrNull())
            assertEquals(listOf(nested), pins.observeShortcutIdentities().first().getOrNull())
        } finally {
            db.close()
        }
    }

    private fun database() = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext(),
        LibraryDatabase::class.java,
    ).addCallback(COLLECTION_PROJECTION_CALLBACK).build()

    private fun query(path: String? = null) = FolderQuery(path?.let { FolderId(volume, it) }, "en", "UTC")

    private suspend fun seed(db: LibraryDatabase, paths: List<String?>) {
        val dao = db.libraryDao()
        val epoch = dao.beginScopeReplacement(MediaAccessScope(MediaGrant.FULL, MediaGrant.FULL))
        dao.insertStaging(paths.mapIndexed { i, path -> row(epoch, i + 1L, path) })
        assertTrue(dao.publishSnapshot("folders", epoch,
            listOf(VolumeCheckpointEntity(volume, "v1", 1, true, ReconcileState.READY, epoch))))
    }

    private fun row(epoch: Long, id: Long, path: String?) = ReconcileStagingEntity(
        runId = "folders", volumeName = volume, kind = MediaKind.IMAGE, mediaStoreId = id,
        relativePath = path, displayName = "$id.jpg", mimeType = "image/jpeg", width = 32, height = 32,
        durationMillis = 0, timelineInstant = id * 1000, dateAdded = id, generationModified = 1,
        size = 128, candidateAccessEpoch = epoch,
    )
}
