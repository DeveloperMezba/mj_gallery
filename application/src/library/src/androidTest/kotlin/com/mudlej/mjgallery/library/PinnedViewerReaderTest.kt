package com.mudlej.mjgallery.library

import com.mudlej.mjgallery.domain.media.AlbumId
import com.mudlej.mjgallery.domain.media.MediaCollection
import com.mudlej.mjgallery.domain.media.MediaCollectionMembership
import com.mudlej.mjgallery.domain.media.MediaKey
import com.mudlej.mjgallery.domain.media.MediaKind
import com.mudlej.mjgallery.domain.media.PinScope
import com.mudlej.mjgallery.domain.media.TimelinePosition
import arrow.core.Either
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PinnedViewerReaderTest {
    private val volume = "external_primary"
    private val camera = "DCIM/Camera/"
    private val pinned = MediaCollection(MediaCollectionMembership.Pinned(PinScope.Timeline))

    @Test fun pinnedWindowIsBoundedAroundTheAnchorInPinOrder() = runBlocking {
        val fixture = TimelineReaderRoomFixture()
        try {
            fixture.publish((1L..60L).map { fixture.staged(volume, MediaKind.IMAGE, it, it * 1_000L, it) })
            val pins = RoomPins(fixture.database)
            pins.pin(PinScope.Timeline, (40L downTo 1L).map(::key))
            val reader = RoomViewerReader(fixture.database)

            val window = window(reader, pinned, 20)

            assertTrue(window.anchorMember)
            assertEquals(key(20), window.current?.key)
            assertEquals((32L downTo 21L).map(::key), window.before.map { it.key })
            assertEquals((19L downTo 8L).map(::key), window.after.map { it.key })
            assertEquals(20, window.ordinal)
            assertEquals(40, window.count)
            val first = window(reader, pinned, 40)
            assertEquals(0, first.ordinal)
            assertTrue(first.before.isEmpty())
            assertEquals(12, first.after.size)
        } finally { fixture.close() }
    }

    @Test fun anUnpinnedAnchorIsReportedAndCanBeReadAroundAFallback() = runBlocking {
        val fixture = TimelineReaderRoomFixture()
        try {
            fixture.publish((1L..10L).map { fixture.staged(volume, MediaKind.IMAGE, it, it * 1_000L, it) })
            val pins = RoomPins(fixture.database)
            pins.pin(PinScope.Timeline, (1L..10L).map(::key))
            val reader = RoomViewerReader(fixture.database)
            pins.unpin(PinScope.Timeline, listOf(key(5)))

            val bare = window(reader, pinned, 5)
            assertFalse(bare.anchorMember)
            assertNull(bare.current)
            assertTrue(bare.before.isEmpty() && bare.after.isEmpty())
            assertEquals(9, bare.count)

            val around = window(reader, pinned, 5, fallbacks = listOf(5L, 6L, 4L))
            assertFalse(around.anchorMember)
            assertEquals(key(6), around.current?.key)
            assertEquals((1L..4L).map(::key), around.before.map { it.key })
            assertEquals((7L..10L).map(::key), around.after.map { it.key })
            assertEquals(4, around.ordinal)
        } finally { fixture.close() }
    }

    @Test fun aHiddenPinnedAnchorKeepsItsPlaceWithoutBeingShown() = runBlocking {
        val fixture = TimelineReaderRoomFixture()
        try {
            fixture.publish((1L..6L).map { fixture.staged(volume, MediaKind.IMAGE, it, it * 1_000L, it) })
            val pins = RoomPins(fixture.database)
            pins.pin(PinScope.Timeline, (1L..6L).map(::key))
            RoomHiddenMedia(fixture.database) {}.hide(listOf(key(3)))
            val reader = RoomViewerReader(fixture.database)

            val window = window(reader, pinned, 3)

            assertTrue(window.anchorMember)
            assertNull(window.current)
            assertEquals(listOf(key(1), key(2)), window.before.map { it.key })
            assertEquals(listOf(key(4), key(5), key(6)), window.after.map { it.key })
            assertEquals(5, window.count)
        } finally { fixture.close() }
    }

    @Test fun anAnchorHiddenAndUnpinnedIsReportedGoneInsteadOfUnpinned() = runBlocking {
        val fixture = TimelineReaderRoomFixture()
        try {
            fixture.publish((1L..6L).map { fixture.staged(volume, MediaKind.IMAGE, it, it * 1_000L, it) })
            val pins = RoomPins(fixture.database)
            pins.pin(PinScope.Timeline, (1L..6L).map(::key))
            RoomHiddenMedia(fixture.database) {}.hide(listOf(key(3)))
            pins.unpin(PinScope.Timeline, listOf(key(3)))
            val reader = RoomViewerReader(fixture.database)

            val window = window(reader, pinned, 3, fallbacks = listOf(4L, 2L))

            assertTrue(window.anchorMember)
            assertNull(window.current)
            assertEquals(listOf(key(1), key(2)), window.before.map { it.key })
            assertEquals(listOf(key(4), key(5), key(6)), window.after.map { it.key })
            assertEquals(2, window.ordinal)
            assertEquals(5, window.count)

            val bare = window(reader, pinned, 3)
            assertTrue(bare.anchorMember)
            assertNull(bare.current)

            pins.unpin(PinScope.Timeline, listOf(key(4)))
            assertFalse(window(reader, pinned, 4, fallbacks = listOf(5L)).anchorMember)
            fixture.database.libraryDao().gateMountedVolumes(emptySet())
            assertTrue(window(reader, pinned, 4, fallbacks = listOf(5L)).anchorMember)
        } finally { fixture.close() }
    }

    @Test fun aDirectoryScopeReadsOnlyItsOwnPinsInItsOwnFolder() = runBlocking {
        val fixture = TimelineReaderRoomFixture()
        try {
            fixture.publish((1L..6L).map {
                fixture.staged(volume, MediaKind.IMAGE, it, it * 1_000L, it).copy(relativePath = if (it <= 3) camera else "Pictures/")
            })
            val pins = RoomPins(fixture.database)
            pins.pin(PinScope.Timeline, (1L..6L).map(::key))
            pins.pin(PinScope.Directory(volume, camera), listOf(key(2), key(1)))
            val reader = RoomViewerReader(fixture.database)

            val window = window(reader, MediaCollection(MediaCollectionMembership.Pinned(PinScope.Directory(volume, camera))), 1)

            assertEquals(listOf(key(2)), window.before.map { it.key })
            assertEquals(key(1), window.current?.key)
            assertTrue(window.after.isEmpty())
            assertEquals(2, window.count)
        } finally { fixture.close() }
    }

    @Test fun onlyThePinnedViewerReadsAgainWhenAPinChanges() = runBlocking {
        val fixture = TimelineReaderRoomFixture()
        try {
            fixture.publish((1L..6L).map {
                fixture.staged(volume, MediaKind.IMAGE, it, it * 1_000L, it).copy(relativePath = camera)
            })
            val pins = RoomPins(fixture.database)
            pins.pin(PinScope.Timeline, listOf(key(1)))
            val reader = RoomViewerReader(fixture.database)
            val anchor = position(2)
            val collections = listOf(
                MediaCollection(MediaCollectionMembership.Timeline),
                MediaCollection(MediaCollectionMembership.Album(AlbumId(volume, camera))),
                MediaCollection(MediaCollectionMembership.Search("2")),
                MediaCollection(MediaCollectionMembership.Hidden()),
            )
            withContext(Dispatchers.Main) {
                val flows = collections.map { reader.observe(it, anchor) } + reader.observe(pinned, position(1))
                val jobs = mutableListOf<Job>()
                val channels = flows.map { flow ->
                    Channel<Either<TimelineReaderFailure, ViewerWindow>>(Channel.UNLIMITED).also { channel ->
                        jobs += launch { flow.collect { channel.send(it) } }
                    }
                }
                try {
                    channels.forEach { withTimeout(5_000) { it.receive() } }
                    pins.pin(PinScope.Timeline, listOf(key(2)))
                    assertEquals(2, withTimeoutOrNull(5_000) { channels.last().receive() }?.getOrNull()?.count)
                    delay(1_000)
                    channels.dropLast(1).forEach { assertTrue(it.tryReceive().isFailure) }
                } finally { jobs.forEach { it.cancel() } }
            }
        } finally { fixture.close() }
    }

    @Test fun aPinnedAnchorWithAnOlderDateAddedIsFoundByItsKey() = runBlocking {
        val fixture = TimelineReaderRoomFixture()
        try {
            fixture.publish((1L..5L).map { fixture.staged(volume, MediaKind.IMAGE, it, it * 1_000L, it) })
            RoomPins(fixture.database).pin(PinScope.Timeline, (1L..5L).map(::key))
            val reader = RoomViewerReader(fixture.database)

            val window = withContext(Dispatchers.Main) {
                requireNotNull(reader.observePinned(pinned, TimelinePosition(3_000L, 99L, key(3)), emptyList()).first().getOrNull())
            }

            assertTrue(window.anchorMember)
            assertEquals(key(3), window.current?.key)
            assertEquals(3L, window.current?.dateAdded)
            assertEquals(2, window.ordinal)
        } finally { fixture.close() }
    }

    @Test fun thePinnedWindowIsNotReadyWhileAccessIsEvaluating() = runBlocking {
        val fixture = TimelineReaderRoomFixture()
        try {
            fixture.publish((1L..3L).map { fixture.staged(volume, MediaKind.IMAGE, it, it * 1_000L, it) })
            RoomPins(fixture.database).pin(PinScope.Timeline, (1L..3L).map(::key))
            fixture.database.openHelper.writableDatabase.execSQL("UPDATE access_state SET phase = 'EVALUATING'")
            val reader = RoomViewerReader(fixture.database)

            val read = withContext(Dispatchers.Main) { reader.observePinned(pinned, position(2), emptyList()).first() }

            assertEquals(TimelineReaderFailure.NOT_READY, read.leftOrNull())
        } finally { fixture.close() }
    }

    private suspend fun window(
        reader: ViewerReader,
        collection: MediaCollection,
        id: Long,
        fallbacks: List<Long> = emptyList(),
    ): ViewerWindow = withContext(Dispatchers.Main) {
        requireNotNull(reader.observePinned(collection, position(id), fallbacks.map(::position)).first().getOrNull())
    }

    private fun position(id: Long) = TimelinePosition(id * 1_000L, id, key(id))

    private fun key(id: Long) = requireNotNull(MediaKey.create(volume, MediaKind.IMAGE, id).getOrNull())
}
