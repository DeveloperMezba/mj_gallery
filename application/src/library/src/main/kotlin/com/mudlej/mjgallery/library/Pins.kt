package com.mudlej.mjgallery.library

import androidx.room.withTransaction
import arrow.core.Either
import com.mudlej.mjgallery.domain.media.AlbumId
import com.mudlej.mjgallery.domain.media.FolderId
import com.mudlej.mjgallery.domain.media.MediaKey
import com.mudlej.mjgallery.domain.media.MediaTile
import com.mudlej.mjgallery.domain.media.PinScope
import com.mudlej.mjgallery.library.db.AlbumPinEntity
import com.mudlej.mjgallery.library.db.FolderChildPageRow
import com.mudlej.mjgallery.library.db.FolderPinEntity
import com.mudlej.mjgallery.library.db.FolderShortcutEntity
import com.mudlej.mjgallery.library.db.LibraryDatabase
import com.mudlej.mjgallery.library.db.MediaPinEntity
import com.mudlej.mjgallery.library.db.PinScopeKind
import com.mudlej.mjgallery.library.db.UNPINNED_RANK
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf

data class PinMediaIdentity(val key: MediaKey, val dateAdded: Long, val relativePath: String)

interface Pins {
    suspend fun pinAlbum(album: AlbumId)
    suspend fun unpinAlbum(album: AlbumId)
    suspend fun albumPinned(album: AlbumId): Boolean
    suspend fun directoryPinned(album: AlbumId): Boolean
    suspend fun pinFolder(folder: FolderId)
    suspend fun unpinFolder(folder: FolderId)
    suspend fun folderPinned(folder: FolderId): Boolean
    suspend fun addShortcut(folder: FolderId)
    suspend fun removeShortcut(folder: FolderId)
    suspend fun hasShortcut(folder: FolderId): Boolean
    suspend fun pin(scope: PinScope, keys: List<MediaKey>): Int
    suspend fun unpin(scope: PinScope, keys: Collection<MediaKey>): Int
    suspend fun pinnedIn(scope: PinScope, keys: Collection<MediaKey>): Set<MediaKey>
    suspend fun pinnedAmong(keys: Collection<MediaKey>): Set<MediaKey>
    suspend fun removeAllPins(keys: Collection<MediaKey>): Int
    suspend fun removeDirectoryPins(album: AlbumId)
    suspend fun prune(): Int
    fun observeStrip(scope: PinScope): Flow<Either<TimelineReaderFailure, List<MediaTile>>>
    fun observePinnedFolders(parent: FolderId?): Flow<List<FolderEntry.Directory>>
    fun observeShortcuts(): Flow<List<FolderEntry.Directory>>
    fun albumPinChanges(): Flow<Unit>
    fun folderPinChanges(): Flow<Unit>
    fun folderTreePinChanges(): Flow<Unit>
    fun mediaPinChanges(): Flow<Unit>
}

@Singleton
class RoomPins @Inject constructor(private val database: LibraryDatabase) : Pins {
    private val dao get() = database.pinDao()

    override suspend fun pinAlbum(album: AlbumId): Unit = database.withTransaction {
        if (albumPinned(album)) return@withTransaction
        val sequence = dao.maxSequence() + 1
        dao.upsertAlbumPin(AlbumPinEntity(album.volumeName, album.relativePath, true, sequence))
        dao.setAlbumRank(album.volumeName, album.relativePath, (PIN_RANK_BASE + sequence).toInt())
    }

    override suspend fun unpinAlbum(album: AlbumId): Unit = database.withTransaction {
        val sequence = dao.albumPin(album.volumeName, album.relativePath)?.sequence
            ?: (dao.maxSequence() + 1)
        dao.upsertAlbumPin(AlbumPinEntity(album.volumeName, album.relativePath, false, sequence))
        dao.setAlbumRank(album.volumeName, album.relativePath, UNPINNED_RANK)
    }

    override suspend fun albumPinned(album: AlbumId): Boolean {
        val pin = dao.albumPin(album.volumeName, album.relativePath)
        return pin?.pinned ?: (defaultAlbumPinRank(album.relativePath) < 2)
    }

    override suspend fun directoryPinned(album: AlbumId): Boolean =
        dao.directoryPinned(album.volumeName, album.relativePath)

    override suspend fun pinFolder(folder: FolderId): Unit = database.withTransaction {
        if (dao.folderPinned(folder.volumeName, folder.relativePath)) return@withTransaction
        dao.upsertFolderPin(FolderPinEntity(folder.volumeName, folder.relativePath, dao.maxSequence() + 1))
    }

    override suspend fun unpinFolder(folder: FolderId): Unit = database.withTransaction {
        dao.deleteFolderPin(folder.volumeName, folder.relativePath)
        Unit
    }

    override suspend fun folderPinned(folder: FolderId): Boolean =
        dao.folderPinned(folder.volumeName, folder.relativePath)

    override suspend fun addShortcut(folder: FolderId): Unit = database.withTransaction {
        if (dao.hasShortcut(folder.volumeName, folder.relativePath)) return@withTransaction
        dao.upsertShortcut(FolderShortcutEntity(folder.volumeName, folder.relativePath, dao.maxSequence() + 1))
    }

    override suspend fun removeShortcut(folder: FolderId): Unit = database.withTransaction {
        dao.deleteShortcut(folder.volumeName, folder.relativePath)
        Unit
    }

    override suspend fun hasShortcut(folder: FolderId): Boolean =
        dao.hasShortcut(folder.volumeName, folder.relativePath)

    override suspend fun pin(scope: PinScope, keys: List<MediaKey>): Int = database.withTransaction {
        val (scopeKind, scopeVolume, scopePath) = scope.parts()
        val distinct = keys.distinct()
        if (distinct.isEmpty()) return@withTransaction 0
        val dateAdded = HashMap<MediaKey, Long>()
        distinct.forEachIdChunk { volume, kind, ids ->
            dao.mediaDatesAdded(volume, kind, ids).forEach {
                dateAdded[persistedMediaKey(volume, kind, it.mediaStoreId)] = it.dateAdded
            }
        }
        var sequence = dao.maxSequence()
        val rows = ArrayList<MediaPinEntity>()
        distinct.forEach { key ->
            val added = dateAdded[key] ?: return@forEach
            dao.deleteStalePin(scopeKind, scopeVolume, scopePath, key.volumeName, key.kind, key.mediaStoreId, added)
            sequence++
            rows += MediaPinEntity(scopeKind, scopeVolume, scopePath, key.volumeName, key.kind,
                key.mediaStoreId, added, sequence)
        }
        dao.insertMediaPins(rows).count { it != -1L }
    }

    override suspend fun unpin(scope: PinScope, keys: Collection<MediaKey>): Int = database.withTransaction {
        val (scopeKind, scopeVolume, scopePath) = scope.parts()
        var removed = 0
        keys.forEachIdChunk { volume, kind, ids ->
            removed += dao.deleteMediaPins(scopeKind, scopeVolume, scopePath, volume, kind, ids)
        }
        removed
    }

    override suspend fun pinnedIn(scope: PinScope, keys: Collection<MediaKey>): Set<MediaKey> {
        if (keys.isEmpty() || !dao.hasMediaPins()) return emptySet()
        val (scopeKind, scopeVolume, scopePath) = scope.parts()
        val pinned = HashSet<MediaKey>()
        keys.forEachIdChunk { volume, kind, ids ->
            dao.pinnedIdsIn(scopeKind, scopeVolume, scopePath, volume, kind, ids)
                .forEach { pinned += persistedMediaKey(volume, kind, it) }
        }
        return pinned
    }

    override suspend fun pinnedAmong(keys: Collection<MediaKey>): Set<MediaKey> {
        if (keys.isEmpty() || !dao.hasMediaPins()) return emptySet()
        val pinned = HashSet<MediaKey>()
        keys.forEachIdChunk { volume, kind, ids ->
            dao.pinnedIds(volume, kind, ids).forEach { pinned += persistedMediaKey(volume, kind, it) }
        }
        return pinned
    }

    override suspend fun removeAllPins(keys: Collection<MediaKey>): Int = database.withTransaction {
        var removed = 0
        keys.forEachIdChunk { volume, kind, ids ->
            removed += dao.deleteAllMediaPins(volume, kind, ids)
        }
        removed
    }

    override suspend fun removeDirectoryPins(album: AlbumId): Unit = database.withTransaction {
        val folder = FolderId(album.volumeName, album.relativePath)
        unpinAlbum(album)
        unpinFolder(folder)
        removeShortcut(folder)
    }

    suspend fun carryMovePins(source: PinMediaIdentity, destination: PinMediaIdentity) =
        carryPins(source, destination)

    suspend fun carryConvertPins(source: PinMediaIdentity, destination: PinMediaIdentity) =
        carryPins(source, destination)

    suspend fun updateCarriedPinDate(previous: PinMediaIdentity, published: PinMediaIdentity) =
        carryPins(previous, published)

    private suspend fun carryPins(source: PinMediaIdentity, destination: PinMediaIdentity): Unit = database.withTransaction {
        val key = source.key
        val target = destination.key
        val rows = dao.mediaPinsOf(key.volumeName, key.kind, key.mediaStoreId)
            .filter { it.dateAdded == source.dateAdded && (it.scopeKind == PinScopeKind.TIMELINE ||
                (it.scopeVolume == key.volumeName && it.scopePath == source.relativePath)) }
        rows.forEach { row ->
            dao.deleteExactPin(row.scopeKind, row.scopeVolume, row.scopePath, row.volumeName, row.kind, row.mediaStoreId, row.dateAdded)
            dao.upsertMediaPin(row.copy(
                scopeVolume = if (row.scopeKind == PinScopeKind.DIRECTORY) target.volumeName else row.scopeVolume,
                scopePath = if (row.scopeKind == PinScopeKind.DIRECTORY) destination.relativePath else row.scopePath,
                volumeName = target.volumeName, kind = target.kind, mediaStoreId = target.mediaStoreId,
                dateAdded = destination.dateAdded,
            ))
        }
    }

    override suspend fun prune(): Int = database.withTransaction { dao.pruneMissingMediaPins() }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    override fun observeStrip(scope: PinScope): Flow<Either<TimelineReaderFailure, List<MediaTile>>> {
        val (scopeKind, scopeVolume, scopePath) = scope.parts()
        return database.invalidationTracker.createFlow("media_pin")
            .mapLatest { dao.scopePins(scopeKind, scopeVolume, scopePath) }
            .distinctUntilChanged()
            .flatMapLatest { pins ->
                if (pins.isEmpty()) flowOf(Either.Right(emptyList()))
                else database.invalidationTracker
                    .createFlow("media_item", "hidden_item", "hidden_album", "access_state", "volume_checkpoint")
                    .mapLatest { read(scopeKind, scopeVolume, scopePath) }
            }.distinctUntilChanged()
    }

    private suspend fun read(
        scopeKind: PinScopeKind,
        scopeVolume: String,
        scopePath: String,
    ): Either<TimelineReaderFailure, List<MediaTile>> = hiddenRead {
        dao.pinnedRows(scopeKind, scopeVolume, scopePath).map { it.item().media }
    }

    override fun albumPinChanges(): Flow<Unit> =
        database.invalidationTracker.createFlow("album_pin").map { }

    override fun observePinnedFolders(parent: FolderId?): Flow<List<FolderEntry.Directory>> =
        folderPinFlow {
            val revision = presentationRevision() ?: return@folderPinFlow emptyList()
            val rows = if (parent == null) {
                database.folderDao().pinnedChildren(revision, null, "")
            } else {
                database.folderDao().pinnedChildren(revision, parent.volumeName, parent.relativePath)
            }
            rows.map { it.directoryEntry() }
        }

    override fun observeShortcuts(): Flow<List<FolderEntry.Directory>> =
        folderPinFlow {
            val revision = presentationRevision() ?: return@folderPinFlow emptyList()
            database.folderDao().shortcuts(revision).map { it.directoryEntry() }
        }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private fun folderPinFlow(
        read: suspend () -> List<FolderEntry.Directory>,
    ): Flow<List<FolderEntry.Directory>> = database.invalidationTracker
        .createFlow("folder_pin", "folder_shortcut", "media_item", "hidden_album",
            "access_state", "volume_checkpoint")
        .mapLatest { read() }
        .distinctUntilChanged()

    private suspend fun presentationRevision(): Long? =
        database.timelineDao().presentationSnapshot()?.presentationRevision

    override fun folderPinChanges(): Flow<Unit> =
        database.invalidationTracker.createFlow("folder_pin", "folder_shortcut").map { }

    override fun folderTreePinChanges(): Flow<Unit> =
        database.invalidationTracker.createFlow("folder_pin").map { }

    override fun mediaPinChanges(): Flow<Unit> =
        database.invalidationTracker.createFlow("media_pin").map { }
}

private fun FolderChildPageRow.directoryEntry() = FolderEntry.Directory(
    FolderId(volumeName, relativePath),
    itemCount,
    coverMedia(),
)

private const val PIN_RANK_BASE = 2

private fun PinScope.parts(): Triple<PinScopeKind, String, String> = when (this) {
    is PinScope.Timeline -> Triple(PinScopeKind.TIMELINE, "", "")
    is PinScope.Directory -> Triple(PinScopeKind.DIRECTORY, volumeName, relativePath)
}
