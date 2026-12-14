package com.mudlej.mjgallery.library

import com.mudlej.mjgallery.domain.media.AlbumId
import com.mudlej.mjgallery.domain.media.MediaCollection
import com.mudlej.mjgallery.domain.media.MediaCollectionMembership
import com.mudlej.mjgallery.domain.media.MediaKey
import com.mudlej.mjgallery.domain.media.MediaKind
import com.mudlej.mjgallery.domain.media.PinScope
import com.mudlej.mjgallery.domain.media.TimelinePosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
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
                val others = collections.map { collection ->
                    async { withTimeoutOrNull(1_500) { reader.observe(collection, anchor).drop(1).first() } }
                }
                val pinnedAgain = async { withTimeoutOrNull(5_000) { reader.observe(pinned, position(1)).drop(1).first() } }
                kotlinx.coroutines.delay(300)
                pins.pin(PinScope.Timeline, listOf(key(2)))
                others.forEach { assertNull(it.await()) }
                assertEquals(2, pinnedAgain.await()?.getOrNull()?.count)
            }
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
