package com.mudlej.mjgallery.library

import com.mudlej.mjgallery.domain.media.MediaAccessScope
import com.mudlej.mjgallery.domain.media.MediaGrant
import com.mudlej.mjgallery.domain.media.MediaKey
import com.mudlej.mjgallery.domain.media.MediaKind
import com.mudlej.mjgallery.domain.media.PinScope
import com.mudlej.mjgallery.library.db.MediaPinEntity
import com.mudlej.mjgallery.library.db.PinScopeKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PinCleanupTest {
    private val volume = "external_primary"
    private val albumA = "Pictures/A/"
    private val albumB = "Pictures/B/"

    @Test fun completedFullRefreshDropsPinsOfGoneItems() = runTest {
        val fixture = LibraryCoordinatorFixture()
        try {
            fixture.mediaStore.rows = listOf(row(volume, MediaKind.IMAGE, 1), row(volume, MediaKind.IMAGE, 2))
            fixture.coordinator.refreshForTest()
            val pins = RoomPins(fixture.database)
            assertEquals(2, pins.pin(PinScope.Timeline, listOf(key(1), key(2))))

            fixture.mediaStore.rows = listOf(row(volume, MediaKind.IMAGE, 2))
            fixture.coordinator.refreshForTest()

            assertEquals(listOf(2L), storedIds(fixture))
        } finally { fixture.close() }
    }

    @Test fun limitedAccessRefreshKeepsPinsOfItemsItCannotSee() = runTest {
        val fixture = LibraryCoordinatorFixture()
        try {
            fixture.mediaStore.rows = listOf(row(volume, MediaKind.IMAGE, 1), row(volume, MediaKind.VIDEO, 2))
            fixture.coordinator.refreshForTest()
            RoomPins(fixture.database).pin(PinScope.Timeline, listOf(key(1), key(2, MediaKind.VIDEO)))

            fixture.permission.scope = MediaAccessScope(MediaGrant.SELECTED, MediaGrant.DENIED)
            fixture.mediaStore.rows = emptyList()
            fixture.coordinator.refreshForTest()
            assertEquals(listOf(1L, 2L), storedIds(fixture))

            fixture.permission.scope = FULL
            fixture.mediaStore.rows = listOf(row(volume, MediaKind.IMAGE, 1), row(volume, MediaKind.VIDEO, 2))
            fixture.coordinator.refreshForTest()
            assertEquals(listOf(1L, 2L), storedIds(fixture))
            assertEquals(setOf(key(1), key(2, MediaKind.VIDEO)),
                RoomPins(fixture.database).pinnedAmong(listOf(key(1), key(2, MediaKind.VIDEO))))
        } finally { fixture.close() }
    }

    @Test fun trashedItemsKeepTheirPins() = runBlocking {
        val fixture = TimelineReaderRoomFixture()
        try {
            val item = fixture.staged(volume, MediaKind.IMAGE, 1, 1_000L, 1L).copy(relativePath = albumA)
            fixture.publish(listOf(item))
            RoomPins(fixture.database).pin(PinScope.Timeline, listOf(key(1)))
            RoomPins(fixture.database).pin(PinScope.Directory(volume, albumA), listOf(key(1)))
            fixture.publish(listOf(item.copy(isTrashed = true)))

            assertEquals(0, cleanup(fixture))
            assertEquals(2, fixture.database.pinDao().mediaPinsOf(volume, MediaKind.IMAGE, 1).size)

            fixture.publish(listOf(fixture.staged(volume, MediaKind.IMAGE, 2, 2_000L, 2L)))
            assertEquals(2, cleanup(fixture))
        } finally { fixture.close() }
    }

    @Test fun unprojectedVolumesKeepTheirPins() = runBlocking {
        val fixture = TimelineReaderRoomFixture()
        try {
            fixture.publish(listOf(fixture.staged(volume, MediaKind.IMAGE, 1, 1_000L, 1L)))
            fixture.database.pinDao().upsertMediaPin(
                MediaPinEntity(PinScopeKind.TIMELINE, "", "", "card", MediaKind.IMAGE, 7, 7, 1),
            )
            assertEquals(0, fixture.database.pinDao().deleteReconciledPins(true, emptyList()))
            assertEquals(1, fixture.database.pinDao().mediaPinsOf("card", MediaKind.IMAGE, 7).size)
        } finally { fixture.close() }
    }

    @Test fun externallyMovedItemsLoseOnlyTheirOldFolderPin() = runBlocking {
        val fixture = TimelineReaderRoomFixture()
        try {
            val item = fixture.staged(volume, MediaKind.IMAGE, 1, 1_000L, 1L).copy(relativePath = albumA)
            fixture.publish(listOf(item))
            val pins = RoomPins(fixture.database)
            pins.pin(PinScope.Timeline, listOf(key(1)))
            pins.pin(PinScope.Directory(volume, albumA), listOf(key(1)))
            fixture.publish(listOf(item.copy(relativePath = albumB)))

            assertEquals(1, cleanup(fixture))
            val left = fixture.database.pinDao().mediaPinsOf(volume, MediaKind.IMAGE, 1)
            assertEquals(listOf(PinScopeKind.TIMELINE), left.map { it.scopeKind })
        } finally { fixture.close() }
    }

    @Test fun itemsInUnfinishedAppOperationsKeepTheirPins() = runBlocking {
        val fixture = TimelineReaderRoomFixture()
        try {
            val rows = (1L..4L).map { fixture.staged(volume, MediaKind.IMAGE, it, it * 1_000L, it).copy(relativePath = albumA) }
            fixture.publish(rows)
            RoomPins(fixture.database).pin(PinScope.Directory(volume, albumA), rows.map { key(it.mediaStoreId) })
            val sql = fixture.database.openHelper.writableDatabase
            sql.execSQL("INSERT INTO transfer_operation (slot, id, kind, phase, destinationVolume, destinationPath, " +
                "cancelRequested, openPicker, needsReview) VALUES (1, 'op', 'MOVE', 'RUNNING', '$volume', '$albumB', 0, 0, 0)")
            sql.execSQL("INSERT INTO transfer_item (operationId, ordinal, sourceVolume, kind, sourceId, sourceVersion, " +
                "sourceGeneration, sourceSize, sourceDateAdded, sourcePath, sourceName, mimeType, writeGranted, phase, bytes) " +
                "VALUES ('op', 0, '$volume', 'IMAGE', 1, 'v', 1, 1, 1, '$albumA', '1', 'image/jpeg', 1, 'MOVING', 0)")
            sql.execSQL("INSERT INTO mutation_key_claim (volumeName, kind, mediaStoreId, operationId) " +
                "VALUES ('$volume', 'IMAGE', 2, 'claim')")
            sql.execSQL("INSERT INTO edit_commit (operationId, mode, phase, sourceVolume, kind, sourceId, sourceName, " +
                "mimeType, extension, stagedPath, stagedBytes, stagedSha256, outputId, originalKept, acknowledged, " +
                "createdAtMillis, targetVolume, outputKind) VALUES ('edit', 'CONVERT', 'WRITING', '$volume', 'IMAGE', 99, " +
                "'x', 'image/jpeg', 'jpg', '/x', 1, 'h', 3, 1, 0, 0, '$volume', 'IMAGE')")
            fixture.publish(rows.map { it.copy(relativePath = albumB) })

            assertEquals(1, cleanup(fixture))
            assertEquals(listOf(1L, 2L, 3L),
                fixture.database.pinDao().scopePins(PinScopeKind.DIRECTORY, volume, albumA).map { it.mediaStoreId }.sorted())

            sql.execSQL("UPDATE transfer_item SET phase = 'DONE'")
            sql.execSQL("DELETE FROM mutation_key_claim")
            sql.execSQL("UPDATE edit_commit SET phase = 'DONE'")
            assertEquals(3, cleanup(fixture))
        } finally { fixture.close() }
    }

    @Test fun openingAStripNeverDeletesPins() = runBlocking {
        val fixture = TimelineReaderRoomFixture()
        try {
            val item = fixture.staged(volume, MediaKind.IMAGE, 1, 1_000L, 1L).copy(relativePath = albumA)
            fixture.publish(listOf(item))
            val pins = RoomPins(fixture.database)
            pins.pin(PinScope.Directory(volume, albumA), listOf(key(1)))
            fixture.publish(listOf(item.copy(relativePath = albumB)))
            withContext(Dispatchers.Main) { pins.observeStrip(PinScope.Directory(volume, albumA)).first() }
            assertTrue(fixture.database.pinDao().mediaPinsOf(volume, MediaKind.IMAGE, 1).isNotEmpty())
        } finally { fixture.close() }
    }

    private suspend fun cleanup(fixture: TimelineReaderRoomFixture): Int {
        val before = pinCount(fixture)
        assertTrue(ReconciledPinCleanup(fixture.database).commit(setOf(volume)) { true })
        return before - pinCount(fixture)
    }

    private fun pinCount(fixture: TimelineReaderRoomFixture): Int =
        fixture.database.query("SELECT COUNT(*) FROM media_pin", emptyArray()).use { it.moveToFirst(); it.getInt(0) }

    private suspend fun storedIds(fixture: LibraryCoordinatorFixture): List<Long> =
        fixture.database.pinDao().scopePins(PinScopeKind.TIMELINE, "", "").map { it.mediaStoreId }.sorted()

    private fun key(id: Long, kind: MediaKind = MediaKind.IMAGE): MediaKey = key(volume, kind, id)
}
