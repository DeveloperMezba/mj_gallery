package com.mudlej.mjgallery.library.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.mudlej.mjgallery.domain.media.MediaKind

internal const val PINNED_ROWS = """
    SELECT m.volumeName, m.kind, m.mediaStoreId, m.relativePath, m.displayName, m.mimeType, m.width,
           m.height, m.durationMillis, m.timelineInstant, m.dateAdded, m.generationModified, m.size
    FROM media_pin AS p INDEXED BY index_media_pin_scope_order
    CROSS JOIN media_item AS m ON m.volumeName = p.volumeName AND m.kind = p.kind
      AND m.mediaStoreId = p.mediaStoreId AND m.dateAdded = p.dateAdded
    CROSS JOIN access_state AS a ON a.singletonId = 1 AND a.phase = 'READY' AND a.accessEpoch = m.accessEpoch
    CROSS JOIN volume_checkpoint AS v ON v.volumeName = m.volumeName AND v.mounted = 1
      AND v.reconcileState = 'READY' AND v.committedAccessEpoch = a.accessEpoch
    WHERE p.scopeKind = :scopeKind AND p.scopeVolume = :scopeVolume AND p.scopePath = :scopePath
      AND ((m.kind = 'IMAGE' AND a.imageGrant != 'DENIED') OR (m.kind = 'VIDEO' AND a.videoGrant != 'DENIED'))
      AND (p.scopeKind = 'TIMELINE' OR (m.volumeName = p.scopeVolume AND COALESCE(m.relativePath, '') = p.scopePath))
      $NOT_HIDDEN_MEDIA $NOT_IN_HIDDEN_ALBUM
    ORDER BY p.sequence
"""

@Dao
abstract class PinDao {
    @Query("""
        SELECT COALESCE(MAX(s), 0) FROM (
            SELECT MAX(sequence) AS s FROM album_pin
            UNION ALL SELECT MAX(sequence) FROM folder_pin
            UNION ALL SELECT MAX(sequence) FROM folder_shortcut
            UNION ALL SELECT MAX(sequence) FROM media_pin)
    """)
    abstract suspend fun maxSequence(): Long

    @Query("SELECT * FROM album_pin WHERE volumeName = :volume AND relativePath = :path")
    abstract suspend fun albumPin(volume: String, path: String): AlbumPinEntity?

    @Upsert abstract suspend fun upsertAlbumPin(row: AlbumPinEntity)

    @Query("DELETE FROM album_pin WHERE volumeName = :volume AND relativePath = :path")
    abstract suspend fun deleteAlbumPin(volume: String, path: String): Int

    @Query("UPDATE album_aggregate SET pinRank = :rank WHERE volumeName = :volume AND relativePath = :path")
    abstract suspend fun setAlbumRank(volume: String, path: String, rank: Int)

    @Query("SELECT EXISTS (SELECT 1 FROM folder_pin WHERE volumeName = :volume AND relativePath = :path)")
    abstract suspend fun folderPinned(volume: String, path: String): Boolean

    @Upsert abstract suspend fun upsertFolderPin(row: FolderPinEntity)

    @Query("DELETE FROM folder_pin WHERE volumeName = :volume AND relativePath = :path")
    abstract suspend fun deleteFolderPin(volume: String, path: String): Int

    @Query("SELECT EXISTS (SELECT 1 FROM folder_shortcut WHERE volumeName = :volume AND relativePath = :path)")
    abstract suspend fun hasShortcut(volume: String, path: String): Boolean

    @Upsert abstract suspend fun upsertShortcut(row: FolderShortcutEntity)

    @Query("DELETE FROM folder_shortcut WHERE volumeName = :volume AND relativePath = :path")
    abstract suspend fun deleteShortcut(volume: String, path: String): Int

    @Query("SELECT mediaStoreId, dateAdded FROM media_item WHERE volumeName = :volume AND kind = :kind AND mediaStoreId IN (:ids)")
    abstract suspend fun mediaDatesAdded(volume: String, kind: MediaKind, ids: List<Long>): List<MediaDateAdded>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertMediaPins(rows: List<MediaPinEntity>): List<Long>

    @Query("""
        DELETE FROM media_pin WHERE scopeKind = :scopeKind AND scopeVolume = :scopeVolume AND scopePath = :scopePath
          AND volumeName = :volume AND kind = :kind AND mediaStoreId IN (:ids)
    """)
    abstract suspend fun deleteMediaPins(
        scopeKind: PinScopeKind,
        scopeVolume: String,
        scopePath: String,
        volume: String,
        kind: MediaKind,
        ids: List<Long>,
    ): Int

    @Query("""
        SELECT DISTINCT mediaStoreId FROM media_pin
        WHERE scopeKind = :scopeKind AND scopeVolume = :scopeVolume AND scopePath = :scopePath
          AND volumeName = :volume AND kind = :kind AND mediaStoreId IN (:ids)
    """)
    abstract suspend fun pinnedIdsIn(
        scopeKind: PinScopeKind,
        scopeVolume: String,
        scopePath: String,
        volume: String,
        kind: MediaKind,
        ids: List<Long>,
    ): List<Long>

    @Query("""
        SELECT DISTINCT mediaStoreId FROM media_pin
        WHERE volumeName = :volume AND kind = :kind AND mediaStoreId IN (:ids)
    """)
    abstract suspend fun pinnedIds(volume: String, kind: MediaKind, ids: List<Long>): List<Long>

    @Query("DELETE FROM media_pin WHERE volumeName = :volume AND kind = :kind AND mediaStoreId IN (:ids)")
    abstract suspend fun deleteAllMediaPins(volume: String, kind: MediaKind, ids: List<Long>): Int

    @Query("SELECT EXISTS (SELECT 1 FROM media_pin)")
    abstract suspend fun hasMediaPins(): Boolean

    @Query("""
        UPDATE OR REPLACE media_pin SET scopeVolume = :toVolume, scopePath = :toPath
        WHERE scopeKind = 'DIRECTORY' AND scopeVolume = :fromVolume AND scopePath = :fromPath
          AND volumeName = :volume AND kind = :kind AND mediaStoreId = :id
    """)
    abstract suspend fun moveDirectoryPins(
        fromVolume: String,
        fromPath: String,
        toVolume: String,
        toPath: String,
        volume: String,
        kind: MediaKind,
        id: Long,
    ): Int

    @Query("SELECT * FROM media_pin WHERE volumeName = :volume AND kind = :kind AND mediaStoreId = :id")
    abstract suspend fun mediaPinsOf(volume: String, kind: MediaKind, id: Long): List<MediaPinEntity>

    @Query("""
        SELECT EXISTS (SELECT 1 FROM album_pin WHERE volumeName = :volume AND relativePath = :path AND pinned = 1)
            OR EXISTS (SELECT 1 FROM folder_pin WHERE volumeName = :volume AND relativePath = :path)
            OR EXISTS (SELECT 1 FROM folder_shortcut WHERE volumeName = :volume AND relativePath = :path)
    """)
    abstract suspend fun directoryPinned(volume: String, path: String): Boolean

    @Query(PINNED_ROWS)
    abstract suspend fun pinnedRows(scopeKind: PinScopeKind, scopeVolume: String, scopePath: String): List<HiddenMediaRow>

    @Query("""
        DELETE FROM media_pin WHERE volumeName IN (
            SELECT v.volumeName FROM volume_checkpoint AS v
            JOIN access_state AS a ON a.singletonId = 1 AND a.phase = 'READY'
              AND a.imageGrant = 'FULL' AND a.videoGrant = 'FULL' AND v.committedAccessEpoch = a.accessEpoch
            WHERE v.mounted = 1 AND v.reconcileState = 'READY')
        AND (
            (NOT EXISTS (SELECT 1 FROM media_item AS m WHERE m.volumeName = media_pin.volumeName
                AND m.kind = media_pin.kind AND m.mediaStoreId = media_pin.mediaStoreId AND m.dateAdded = media_pin.dateAdded)
            AND NOT EXISTS (SELECT 1 FROM trash_item AS t WHERE t.volumeName = media_pin.volumeName
                AND t.kind = media_pin.kind AND t.mediaStoreId = media_pin.mediaStoreId AND t.dateAdded = media_pin.dateAdded))
            OR (media_pin.scopeKind = 'DIRECTORY' AND EXISTS (SELECT 1 FROM media_item AS m WHERE m.volumeName = media_pin.volumeName
                AND m.kind = media_pin.kind AND m.mediaStoreId = media_pin.mediaStoreId AND m.dateAdded = media_pin.dateAdded
                AND (m.volumeName != media_pin.scopeVolume OR COALESCE(m.relativePath, '') != media_pin.scopePath)))
        )
    """)
    abstract suspend fun pruneMissingMediaPins(): Int
}
