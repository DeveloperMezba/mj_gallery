package com.mudlej.mjgallery.library

import com.mudlej.mjgallery.domain.media.AlbumId
import com.mudlej.mjgallery.domain.media.FolderId
import com.mudlej.mjgallery.domain.media.MediaKey
import com.mudlej.mjgallery.domain.media.MediaKind
import com.mudlej.mjgallery.domain.media.PinScope
import com.mudlej.mjgallery.library.db.MediaPinEntity
import com.mudlej.mjgallery.library.db.PinScopeKind
import com.mudlej.mjgallery.library.db.PINNED_ROWS
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PinsTest {
    private val volume = "external_primary"
    private val camera = "DCIM/Camera/"
    private val screenshots = "Pictures/Screenshots/"
    private val albumA = "Pictures/A/"
    private val albumB = "Pictures/B/"
    private val other = "Pictures/Other/"

    @Test fun albumsFollowPinOrderAndDefaultsCanBeUnpinned() = runBlocking {
        val fixture = TimelineReaderRoomFixture()
        try {
            val rows = listOf(
                fixture.staged(volume, MediaKind.IMAGE, 1, 1_000L, 1L).copy(relativePath = camera),
                fixture.staged(volume, MediaKind.IMAGE, 2, 2_000L, 2L).copy(relativePath = screenshots),
                fixture.staged(volume, MediaKind.IMAGE, 3, 3_000L, 3L).copy(relativePath = albumA),
                fixture.staged(volume, MediaKind.IMAGE, 4, 4_000L, 4L).copy(relativePath = albumB),
            )
            fixture.publish(rows)
            val pins = RoomPins(fixture.database)
            assertEquals(listOf(camera, screenshots, albumB, albumA), order(fixture))
            assertTrue(summaries(fixture).getValue(camera).pinned)
            assertFalse(summaries(fixture).getValue(camera).marked)

            pins.pinAlbum(AlbumId(volume, albumA))
            assertEquals(listOf(camera, screenshots, albumA, albumB), order(fixture))
            val pinned = summaries(fixture)
            assertTrue(pinned.getValue(albumA).pinned)
            assertTrue(pinned.getValue(albumA).marked)
            assertTrue(pinned.getValue(camera).pinned)
            assertTrue(pinned.getValue(camera).marked)
            assertTrue(pinned.getValue(screenshots).marked)
            assertFalse(pinned.getValue(albumB).pinned)
            assertFalse(pinned.getValue(albumB).marked)

            pins.unpinAlbum(AlbumId(volume, albumA))
            pins.unpinAlbum(AlbumId(volume, camera))
            assertTrue(summaries(fixture).getValue(screenshots).marked)
            pins.pinAlbum(AlbumId(volume, albumA))
            pins.pinAlbum(AlbumId(volume, albumB))
            pins.pinAlbum(AlbumId(volume, camera))
            assertEquals(listOf(screenshots, albumA, albumB, camera), order(fixture))
            assertTrue(summaries(fixture).getValue(camera).marked)

            fixture.publish(rows)
            assertEquals(listOf(screenshots, albumA, albumB, camera), order(fixture))

            assertTrue(pins.albumPinned(AlbumId(volume, camera)))
            pins.unpinAlbum(AlbumId(volume, screenshots))
            assertFalse(pins.albumPinned(AlbumId(volume, screenshots)))
            pins.unpinAlbum(AlbumId(volume, albumA))
            pins.unpinAlbum(AlbumId(volume, albumB))
            pins.unpinAlbum(AlbumId(volume, camera))
            pins.pinAlbum(AlbumId(volume, screenshots))
            assertTrue(summaries(fixture).getValue(screenshots).marked)
        } finally { fixture.close() }
    }

    @Test fun memoriesStillUseCameraAfterUnpinning() = runBlocking {
        val fixture = TimelineReaderRoomFixture()
        try {
            val rows = listOf(
                fixture.staged(volume, MediaKind.IMAGE, 1, 1_000L, 1L).copy(relativePath = camera),
                fixture.staged(volume, MediaKind.IMAGE, 2, 2_000L, 2L).copy(relativePath = albumA),
            )
            fixture.publish(rows)
            RoomPins(fixture.database).unpinAlbum(AlbumId(volume, camera))
            val choices = fixture.database.memorySourceDao().choices(revision(fixture))
            assertTrue(choices.single { it.album.relativePath == camera }.included)
        } finally { fixture.close() }
    }

    @Test fun pinnedStripFollowsScopeOrderHidingAndReusedIds() = runBlocking {
        val fixture = TimelineReaderRoomFixture()
        try {
            val rows = (1L..6L).map { id ->
                fixture.staged(volume, MediaKind.IMAGE, id, id * 1_000L, id)
                    .copy(relativePath = if (id <= 4) camera else other)
            }
            fixture.publish(rows)
            val pins = RoomPins(fixture.database)
            val directory = PinScope.Directory(volume, camera)

            assertEquals(3, pins.pin(PinScope.Timeline, listOf(key(3), key(1), key(5))))
            assertEquals(1, pins.pin(directory, listOf(key(2))))
            assertEquals(listOf(key(3), key(1), key(5)), strip(pins, PinScope.Timeline))
            assertEquals(listOf(key(2)), strip(pins, directory))
            pins.pin(directory, listOf(key(5)))
            assertEquals(listOf(key(2)), strip(pins, directory))

            val hidden = RoomHiddenMedia(fixture.database) {}
            assertEquals(1, hidden.hide(listOf(key(3))))
            assertEquals(listOf(key(1), key(5)), strip(pins, PinScope.Timeline))
            assertEquals(1, hidden.unhide(listOf(key(3))))
            assertEquals(listOf(key(3), key(1), key(5)), strip(pins, PinScope.Timeline))

            assertEquals(setOf(key(1), key(2)), pins.pinnedAmong(listOf(key(1), key(2), key(4))))
            assertEquals(setOf(key(1)), pins.pinnedIn(PinScope.Timeline, listOf(key(1), key(2))))
            assertEquals(1, pins.unpin(PinScope.Timeline, listOf(key(1))))
            assertEquals(listOf(key(3), key(5)), strip(pins, PinScope.Timeline))

            fixture.publish(rows.map { if (it.mediaStoreId == 3L) it.copy(dateAdded = 999L) else it })
            assertEquals(listOf(key(5)), strip(pins, PinScope.Timeline))
            assertEquals(emptySet<MediaKey>(), pins.pinnedAmong(listOf(key(3))))
            assertEquals(emptySet<MediaKey>(), pins.pinnedIn(directory, listOf(key(5))))
            assertEquals(2, pins.prune())
            assertEquals(listOf(key(5)), strip(pins, PinScope.Timeline))
            assertEquals(listOf(key(2)), strip(pins, directory))
        } finally { fixture.close() }
    }

    @Test fun stalePinIsReplacedAndAlbumMarkersPersist() = runBlocking {
        val fixture = TimelineReaderRoomFixture()
        try {
            val row = fixture.staged(volume, MediaKind.IMAGE, 1, 1_000L, 1L).copy(relativePath = albumA)
            val cameraRow = fixture.staged(volume, MediaKind.IMAGE, 2, 2_000L, 2L).copy(relativePath = camera)
            fixture.publish(listOf(row, cameraRow))
            val pins = RoomPins(fixture.database)
            pins.pinAlbum(AlbumId(volume, albumA))
            pins.unpinAlbum(AlbumId(volume, albumA))
            assertTrue(summaries(fixture).getValue(camera).marked)
            assertEquals(1, pins.pin(PinScope.Timeline, listOf(key(1))))
            fixture.publish(listOf(row.copy(dateAdded = row.dateAdded + 1), cameraRow))
            assertTrue(pins.pinnedAmong(listOf(key(1))).isEmpty())
            assertEquals(1, pins.pin(PinScope.Timeline, listOf(key(1))))
            assertEquals(setOf(key(1)), pins.pinnedIn(PinScope.Timeline, listOf(key(1))))
        } finally { fixture.close() }
    }

    @Test fun carriedPinsAreIdempotentAndPublishedDateCanChange() = runBlocking {
        val fixture = TimelineReaderRoomFixture()
        try {
            val row = fixture.staged(volume, MediaKind.IMAGE, 1, 1_000L, 1L).copy(relativePath = albumA)
            fixture.publish(listOf(row))
            val pins = RoomPins(fixture.database)
            pins.pin(PinScope.Timeline, listOf(key(1)))
            pins.pin(PinScope.Directory(volume, albumA), listOf(key(1)))
            val source = PinMediaIdentity(key(1), row.dateAdded, albumA)
            val destination = PinMediaIdentity(key(2), row.dateAdded + 1, albumB)
            pins.carryMovePins(source, destination)
            pins.carryMovePins(source, destination)
            val published = destination.copy(dateAdded = destination.dateAdded + 1)
            pins.updateCarriedPinDate(destination, published)
            pins.updateCarriedPinDate(destination, published)
            val rows = fixture.database.pinDao().mediaPinsOf(volume, MediaKind.IMAGE, 2)
            assertEquals(2, rows.size)
            assertTrue(rows.all { it.dateAdded == published.dateAdded })
            assertTrue(rows.any { it.scopePath == albumB })
            assertTrue(fixture.database.pinDao().mediaPinsOf(volume, MediaKind.IMAGE, 1).isEmpty())
        } finally { fixture.close() }
    }

    @Test fun pruneRetainsPinsForUnprojectedItems() = runBlocking {
        val fixture = TimelineReaderRoomFixture()
        try {
            fixture.database.pinDao().upsertMediaPin(MediaPinEntity(
                PinScopeKind.TIMELINE, "", "", volume, MediaKind.IMAGE, 42, 10, 1,
            ))
            assertEquals(0, RoomPins(fixture.database).prune())
            assertEquals(1, fixture.database.pinDao().mediaPinsOf(volume, MediaKind.IMAGE, 42).size)
        } finally { fixture.close() }
    }

    @Test fun stripQueryUsesTheScopeIndexAndTheMediaKey() {
        val fixture = TimelineReaderRoomFixture()
        try {
            val explained = PINNED_ROWS
                .replace(":scopeKind", "'TIMELINE'")
                .replace(":scopeVolume", "''")
                .replace(":scopePath", "''")
            val plan = fixture.database.query("EXPLAIN QUERY PLAN $explained", emptyArray()).use { cursor ->
                buildList {
                    val detail = cursor.getColumnIndexOrThrow("detail")
                    while (cursor.moveToNext()) add(cursor.getString(detail))
                }
            }
            assertTrue(plan.toString(), plan.any { it.contains("index_media_pin_scope_order") })
            assertFalse(plan.toString(), plan.any { it.contains("SCAN m") })
        } finally { fixture.close() }
    }

    @Test fun movingADirectoryPinFollowsTheItemToItsNewPath() = runBlocking {
        val fixture = TimelineReaderRoomFixture()
        try {
            fixture.publish(listOf(fixture.staged(volume, MediaKind.IMAGE, 1, 1_000L, 1L).copy(relativePath = albumA)))
            val pins = RoomPins(fixture.database)
            val from = PinScope.Directory(volume, albumA)
            val to = PinScope.Directory(volume, albumB)
            assertEquals(1, pins.pin(from, listOf(key(1))))
            assertEquals(listOf(key(1)), strip(pins, from))

            pins.carryMovePins(PinMediaIdentity(key(1), 1L, albumA), PinMediaIdentity(key(1), 1L, albumB))

            fixture.publish(listOf(fixture.staged(volume, MediaKind.IMAGE, 1, 1_000L, 1L).copy(relativePath = albumB)))
            assertEquals(emptySet<MediaKey>(), pins.pinnedIn(from, listOf(key(1))))
            assertEquals(setOf(key(1)), pins.pinnedIn(to, listOf(key(1))))
        } finally { fixture.close() }
    }

    @Test fun carryingOntoAnItemAlreadyPinnedKeepsItsNewerPinAndAMoveKeepsItsOwnTimelinePin() = runBlocking {
        val fixture = TimelineReaderRoomFixture()
        try {
            fixture.publish((1L..3L).map { fixture.staged(volume, MediaKind.IMAGE, it, it * 1_000L, it).copy(relativePath = albumA) })
            val pins = RoomPins(fixture.database)
            pins.pin(PinScope.Timeline, listOf(key(1)))
            pins.pin(PinScope.Timeline, listOf(key(3)))
            pins.pin(PinScope.Timeline, listOf(key(2)))

            pins.carryConvertPins(PinMediaIdentity(key(1), 1L, albumA), PinMediaIdentity(key(2), 2L, albumA))
            assertEquals(listOf(key(3), key(2)), strip(pins, PinScope.Timeline))

            pins.carryMovePins(PinMediaIdentity(key(3), 3L, albumA), PinMediaIdentity(key(3), 3L, albumB))
            assertEquals(listOf(key(3), key(2)), strip(pins, PinScope.Timeline))
        } finally { fixture.close() }
    }

    @Test fun directoryPinnedTracksAlbumsFoldersAndShortcuts() = runBlocking {
        val fixture = TimelineReaderRoomFixture()
        try {
            fixture.publish(listOf(fixture.staged(volume, MediaKind.IMAGE, 1, 1_000L, 1L).copy(relativePath = albumA)))
            val pins = RoomPins(fixture.database)
            val album = AlbumId(volume, albumA)
            val folder = FolderId(volume, albumA)

            assertFalse(pins.directoryPinned(album))
            pins.pinAlbum(album)
            assertTrue(pins.directoryPinned(album))
            pins.unpinAlbum(album)
            assertFalse(pins.directoryPinned(album))

            pins.addShortcut(folder)
            assertTrue(pins.directoryPinned(album))
            pins.removeShortcut(folder)
            assertFalse(pins.directoryPinned(album))

            val camera = AlbumId(volume, "DCIM/Camera/")
            assertTrue(pins.directoryPinned(camera))
            pins.removeDirectoryPins(camera)
            assertFalse(pins.directoryPinned(camera))
            pins.pinAlbum(camera)
            assertTrue(pins.directoryPinned(camera))
        } finally { fixture.close() }
    }

    private suspend fun revision(fixture: TimelineReaderRoomFixture): Long =
        requireNotNull(fixture.database.albumDao().presentationSnapshot()).presentationRevision

    private suspend fun order(fixture: TimelineReaderRoomFixture): List<String> {
        val expected = revision(fixture)
        return fixture.database.albumDao().catalogStart(expected, 10).map { it.relativePath }
    }

    private suspend fun summaries(fixture: TimelineReaderRoomFixture): Map<String, AlbumSummary> {
        val expected = revision(fixture)
        return fixture.database.albumDao().catalogStart(expected, 10)
            .mapIndexed { index, row -> row.relativePath to row.toCatalogItem(index, expected).summary }
            .toMap()
    }

    private suspend fun strip(pins: Pins, scope: PinScope): List<MediaKey> = withContext(Dispatchers.Main) {
        requireNotNull(pins.observeStrip(scope).first().getOrNull()).map { it.key }
    }

    private fun key(id: Long) = requireNotNull(MediaKey.create(volume, MediaKind.IMAGE, id).getOrNull())
}
