package com.mudlej.mjgallery.library

import android.database.sqlite.SQLiteException
import androidx.test.ext.junit.runners.AndroidJUnit4
import arrow.core.Either
import com.mudlej.mjgallery.domain.media.MediaKind
import com.mudlej.mjgallery.domain.media.PinScope
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MovePinCarryTest {
    private lateinit var fixture: LibraryCoordinatorFixture
    private lateinit var exact: ExactMediaAccess
    private lateinit var pins: RoomPins
    private val sourcePath = "Pictures/Source/"
    private val targetPath = "Pictures/Target/"
    private val source = key("external_primary", MediaKind.IMAGE, 1)
    private val output = key("card", MediaKind.IMAGE, 101)

    @Before fun setup() = runBlocking {
        fixture = LibraryCoordinatorFixture()
        fixture.mediaStore.rows = listOf(
            row(source.volumeName, MediaKind.IMAGE, 1).copy(relativePath = sourcePath),
            row(output.volumeName, MediaKind.IMAGE, 101).copy(relativePath = targetPath),
        )
        fixture.coordinator.refreshForTest()
        val authority = MutationAuthority(fixture.database, fixture.permission, fixture.volumes, fixture.mediaStore, fixture.gates)
        exact = ExactMediaAccess(authority, fixture.mediaStore, fixture.volumes, fixture.permission, fixture.gates, fixture.database)
        pins = RoomPins(fixture.database)
        assertEquals(1, pins.pin(PinScope.Timeline, listOf(source)))
        assertEquals(1, pins.pin(PinScope.Directory(source.volumeName, sourcePath), listOf(source)))
    }

    @After fun close() = fixture.close()

    @Test fun removingTheSourceOnOneVolumeCarriesItsPinsToTheCopyOnTheOther() = runBlocking {
        fixture.mediaStore.rows = fixture.mediaStore.rows.filterNot { it.volumeName == source.volumeName }
        val carry = companion(PinMediaIdentity(source, 1, sourcePath), PinMediaIdentity(output, 101, targetPath))
        repeat(2) {
            assertEquals(Either.Right(null), exact.projectEventually(source, "v1", carry) { it == null })
            assertEquals(setOf(output), pins.pinnedIn(PinScope.Timeline, listOf(output)))
            assertEquals(setOf(output), pins.pinnedIn(PinScope.Directory(output.volumeName, targetPath), listOf(output)))
            assertTrue(fixture.database.pinDao().mediaPinsOf(source.volumeName, source.kind, source.mediaStoreId).isEmpty())
        }
        pins.prune()
        assertEquals(setOf(output), pins.pinnedIn(PinScope.Directory(output.volumeName, targetPath), listOf(output)))
    }

    @Test fun relocatingWithinAVolumeRescopesTheFolderPinWithTheProjection() = runBlocking {
        fixture.mediaStore.rows = fixture.mediaStore.rows.map { if (it.volumeName == source.volumeName) it.copy(relativePath = targetPath) else it }
        val carry = companion(PinMediaIdentity(source, 1, sourcePath), PinMediaIdentity(source, 1, targetPath))
        val moved = exact.projectEventually(source, "v1", carry) { it?.relativePath == targetPath }
        assertTrue(moved is Either.Right)
        assertEquals(setOf(source), pins.pinnedIn(PinScope.Timeline, listOf(source)))
        assertEquals(setOf(source), pins.pinnedIn(PinScope.Directory(source.volumeName, targetPath), listOf(source)))
        assertTrue(pins.pinnedIn(PinScope.Directory(source.volumeName, sourcePath), listOf(source)).isEmpty())
        pins.prune()
        assertEquals(setOf(source), pins.pinnedIn(PinScope.Directory(source.volumeName, targetPath), listOf(source)))
    }

    @Test fun aFailedCarryFailsTheProjectionSoTheMoveCanBeRetried() = runBlocking {
        fixture.mediaStore.rows = fixture.mediaStore.rows.map { if (it.volumeName == source.volumeName) it.copy(relativePath = targetPath) else it }
        val broken = ProjectionCompanion { throw SQLiteException("carry failed") }
        assertThrows(SQLiteException::class.java) {
            runBlocking { exact.projectEventually(source, "v1", broken) { it?.relativePath == targetPath } }
        }
        assertEquals(sourcePath, projectedPath())
        assertEquals(setOf(source), pins.pinnedIn(PinScope.Directory(source.volumeName, sourcePath), listOf(source)))
        val carry = companion(PinMediaIdentity(source, 1, sourcePath), PinMediaIdentity(source, 1, targetPath))
        assertTrue(exact.projectEventually(source, "v1", carry) { it?.relativePath == targetPath } is Either.Right)
        assertEquals(targetPath, projectedPath())
        assertEquals(setOf(source), pins.pinnedIn(PinScope.Timeline, listOf(source)))
        assertEquals(setOf(source), pins.pinnedIn(PinScope.Directory(source.volumeName, targetPath), listOf(source)))
    }

    private fun projectedPath() = fixture.database.openHelper.readableDatabase.query(
        "SELECT relativePath FROM media_item WHERE volumeName = ? AND mediaStoreId = ?", arrayOf<Any?>(source.volumeName, 1L),
    ).use { assertTrue(it.moveToFirst()); it.getString(0) }

    private fun companion(from: PinMediaIdentity, to: PinMediaIdentity) =
        ProjectionCompanion { pins.carryMovePins(from, to) }
}
