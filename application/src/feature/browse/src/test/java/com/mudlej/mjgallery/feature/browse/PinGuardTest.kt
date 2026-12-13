package com.mudlej.mjgallery.feature.browse

import arrow.core.Either
import com.mudlej.mjgallery.domain.media.AlbumId
import com.mudlej.mjgallery.domain.media.FolderId
import com.mudlej.mjgallery.domain.media.MediaKey
import com.mudlej.mjgallery.domain.media.MediaKind
import com.mudlej.mjgallery.domain.media.MediaTile
import com.mudlej.mjgallery.domain.media.PinScope
import com.mudlej.mjgallery.domain.media.PinnedChange
import com.mudlej.mjgallery.domain.media.ShareLock
import com.mudlej.mjgallery.library.FolderEntry
import com.mudlej.mjgallery.library.Pins
import com.mudlej.mjgallery.library.TimelineReaderFailure
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class PinGuardTest {
    companion object {
        init {
            System.setProperty("kotlinx.coroutines.fast.service.loader", "false")
        }
    }

    private val a = key(1)
    private val b = key(2)
    private val album = AlbumId("external_primary", "Pictures/Trips/")

    @Test
    fun `unpinned items go ahead without asking`() {
        val model = PinGuardViewModel(FakePins())
        var ran = 0
        model.items(PinnedChange.TRASH, listOf(a, b)) { ran++ }
        assertEquals(1, ran)
        assertNull(model.asking.value)
    }

    @Test
    fun `pinned items ask, and keep runs the action with the pins in place`() {
        val pins = FakePins(pinned = setOf(b))
        val model = PinGuardViewModel(pins)
        var ran = 0
        model.items(PinnedChange.HIDE, listOf(a, b)) { ran++ }
        assertEquals(0, ran)
        assertEquals(PinGuardAsk(PinnedChange.HIDE, 1, false), model.asking.value)
        model.keep()
        assertEquals(1, ran)
        assertEquals(emptyList<MediaKey>(), pins.removed)
        assertNull(model.asking.value)
    }

    @Test
    fun `remove clears the pins first, cancel does nothing`() {
        val pins = FakePins(pinned = setOf(a, b))
        val model = PinGuardViewModel(pins)
        var ran = 0
        model.items(PinnedChange.TRASH, listOf(a, b)) { ran++ }
        model.dismiss()
        assertEquals(0, ran)
        model.items(PinnedChange.TRASH, listOf(a, b)) { ran++ }
        model.remove()
        assertEquals(1, ran)
        assertEquals(listOf(a, b), pins.removed)
    }

    @Test
    fun `locking a pinned folder asks and removes the folder pins`() {
        val pins = FakePins(directory = true)
        val model = PinGuardViewModel(pins)
        var ran = 0
        model.lock(ShareLock.Folder(FolderId(album.volumeName, album.relativePath))) { ran++ }
        assertEquals(PinGuardAsk(PinnedChange.LOCK, 1, true), model.asking.value)
        model.remove()
        assertEquals(1, ran)
        assertEquals(listOf(album), pins.removedDirectories)
    }

    @Test
    fun `a failing pin lookup never blocks the action`() {
        val model = PinGuardViewModel(FakePins(failing = true))
        var ran = 0
        model.items(PinnedChange.TRASH, listOf(a)) { ran++ }
        model.directory(PinnedChange.HIDE, album) { ran++ }
        assertEquals(2, ran)
        assertNull(model.asking.value)
    }

    private fun key(id: Long) = requireNotNull(MediaKey.create("external_primary", MediaKind.IMAGE, id).getOrNull())

    private class FakePins(
        private val pinned: Set<MediaKey> = emptySet(),
        private val directory: Boolean = false,
        private val failing: Boolean = false,
    ) : Pins {
        val removed = mutableListOf<MediaKey>()
        val removedDirectories = mutableListOf<AlbumId>()

        override suspend fun pinnedAmong(keys: Collection<MediaKey>): Set<MediaKey> {
            if (failing) throw IllegalStateException()
            return keys.filterTo(HashSet()) { it in pinned }
        }
        override suspend fun directoryPinned(album: AlbumId): Boolean {
            if (failing) throw IllegalStateException()
            return directory
        }
        override suspend fun removeAllPins(keys: Collection<MediaKey>): Int { removed += keys; return keys.size }
        override suspend fun removeDirectoryPins(album: AlbumId) { removedDirectories += album }
        override suspend fun pinAlbum(album: AlbumId) = Unit
        override suspend fun unpinAlbum(album: AlbumId) = Unit
        override suspend fun albumPinned(album: AlbumId) = false
        override suspend fun pinFolder(folder: FolderId) = Unit
        override suspend fun unpinFolder(folder: FolderId) = Unit
        override suspend fun folderPinned(folder: FolderId) = false
        override suspend fun addShortcut(folder: FolderId) = Unit
        override suspend fun removeShortcut(folder: FolderId) = Unit
        override suspend fun hasShortcut(folder: FolderId) = false
        override suspend fun pin(scope: PinScope, keys: List<MediaKey>) = 0
        override suspend fun unpin(scope: PinScope, keys: Collection<MediaKey>) = 0
        override suspend fun pinnedIn(scope: PinScope, keys: Collection<MediaKey>) = emptySet<MediaKey>()
        override suspend fun prune() = 0
        override fun observeStrip(scope: PinScope): Flow<Either<TimelineReaderFailure, List<MediaTile>>> = emptyFlow()
        override fun observePinnedFolders(parent: FolderId?): Flow<List<FolderEntry.Directory>> = emptyFlow()
        override fun observeShortcuts(): Flow<List<FolderEntry.Directory>> = emptyFlow()
        override fun albumPinChanges(): Flow<Unit> = emptyFlow()
        override fun folderPinChanges(): Flow<Unit> = emptyFlow()
        override fun folderTreePinChanges(): Flow<Unit> = emptyFlow()
        override fun mediaPinChanges(): Flow<Unit> = emptyFlow()
    }
}
