package com.mudlej.mjgallery.library.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.mudlej.mjgallery.domain.media.MediaKind

internal const val PINNED_JOINS = """
    FROM media_pin AS p INDEXED BY index_media_pin_scope_order
    CROSS JOIN media_item AS m ON m.volumeName = p.volumeName AND m.kind = p.kind
      AND m.mediaStoreId = p.mediaStoreId AND m.dateAdded = p.dateAdded
    CROSS JOIN access_state AS a ON a.singletonId = 1 AND a.phase = 'READY' AND a.accessEpoch = m.accessEpoch
    CROSS JOIN volume_checkpoint AS v ON v.volumeName = m.volumeName AND v.mounted = 1
      AND v.reconcileState = 'READY' AND v.committedAccessEpoch = a.accessEpoch
"""
internal const val PINNED_VISIBILITY = """
      AND ((m.kind = 'IMAGE' AND a.imageGrant != 'DENIED') OR (m.kind = 'VIDEO' AND a.videoGrant != 'DENIED'))
      AND (p.scopeKind = 'TIMELINE' OR (m.volumeName = p.scopeVolume AND COALESCE(m.relativePath, '') = p.scopePath))
      $NOT_HIDDEN_MEDIA $NOT_IN_HIDDEN_ALBUM
"""
internal const val PINNED_VISIBLE_NAMED = PINNED_JOINS + " WHERE p.scopeKind = :scopeKind AND p.scopeVolume = :scopeVolume AND p.scopePath = :scopePath " + PINNED_VISIBILITY
internal const val PINNED_VISIBLE_POSITIONAL = PINNED_JOINS + " WHERE p.scopeKind = ? AND p.scopeVolume = ? AND p.scopePath = ? " + PINNED_VISIBILITY

internal const val PINNED_ROWS = """
    SELECT m.volumeName, m.kind, m.mediaStoreId, m.relativePath, m.displayName, m.mimeType, m.width,
           m.height, m.durationMillis, m.timelineInstant, m.dateAdded, ${TimelineSql.TILE_GENERATIONS}
    $PINNED_VISIBLE_NAMED
    ORDER BY p.sequence
"""

private const val SAME_ITEM = """m.volumeName = media_pin.volumeName AND m.kind = media_pin.kind
    AND m.mediaStoreId = media_pin.mediaStoreId AND m.dateAdded = media_pin.dateAdded"""

internal const val RECONCILED_PIN_CLEANUP = """
    DELETE FROM media_pin WHERE (:allVolumes OR media_pin.volumeName IN (:volumes)) AND media_pin.volumeName IN (
        SELECT v.volumeName FROM volume_checkpoint AS v
        JOIN access_state AS a ON a.singletonId = 1 AND a.phase = 'READY'
          AND a.imageGrant = 'FULL' AND a.videoGrant = 'FULL' AND v.committedAccessEpoch = a.accessEpoch
        WHERE v.mounted = 1 AND v.reconcileState = 'READY')
      AND (NOT EXISTS (SELECT 1 FROM media_item AS m WHERE $SAME_ITEM)
        OR (media_pin.scopeKind = 'DIRECTORY' AND EXISTS (SELECT 1 FROM media_item AS m WHERE $SAME_ITEM
          AND (m.volumeName != media_pin.scopeVolume OR COALESCE(m.relativePath, '') != media_pin.scopePath))))
      AND NOT EXISTS (SELECT 1 FROM trash_item AS m WHERE $SAME_ITEM)
      AND NOT EXISTS (SELECT 1 FROM mutation_key_claim AS c WHERE c.volumeName = media_pin.volumeName
        AND c.kind = media_pin.kind AND c.mediaStoreId = media_pin.mediaStoreId)
      AND NOT EXISTS (SELECT 1 FROM transfer_item AS ti LEFT JOIN transfer_operation AS op ON op.id = ti.operationId
        WHERE ti.phase NOT IN ('DONE', 'SKIPPED') AND ti.kind = media_pin.kind
          AND ((ti.sourceVolume = media_pin.volumeName AND ti.sourceId = media_pin.mediaStoreId)
            OR (op.destinationVolume = media_pin.volumeName AND ti.outputId = media_pin.mediaStoreId)))
      AND NOT EXISTS (SELECT 1 FROM edit_commit AS e WHERE e.phase NOT IN ('DONE', 'FAILED')
        AND ((e.sourceVolume = media_pin.volumeName AND e.kind = media_pin.kind AND e.sourceId = media_pin.mediaStoreId)
          OR (COALESCE(e.targetVolume, e.sourceVolume) = media_pin.volumeName
            AND COALESCE(e.outputKind, e.kind) = media_pin.kind AND e.outputId = media_pin.mediaStoreId)))
"""

@Dao
abstract class PinDao {
    @Query("INSERT OR IGNORE INTO pin_sequence (singletonId, lastSequence) VALUES (1, 0)")
    protected abstract suspend fun seedSequence()

    @Query("UPDATE pin_sequence SET lastSequence = lastSequence + :count WHERE singletonId = 1")
    protected abstract suspend fun advanceSequence(count: Int)

    @Query("SELECT lastSequence FROM pin_sequence WHERE singletonId = 1")
    abstract suspend fun lastSequence(): Long

    @Transaction
    open suspend fun reserveSequences(count: Int): Long {
        seedSequence()
        advanceSequence(count)
        return lastSequence() - count + 1
    }

    @Query("SELECT * FROM album_pin WHERE volumeName = :volume AND relativePath = :path")
    abstract suspend fun albumPin(volume: String, path: String): AlbumPinEntity?

    @Upsert abstract suspend fun upsertAlbumPin(row: AlbumPinEntity)

    @Query("DELETE FROM album_pin WHERE volumeName = :volume AND relativePath = :path")
    abstract suspend fun deleteAlbumPin(volume: String, path: String): Int

    @Query("UPDATE album_aggregate SET pinRank = :rank WHERE volumeName = :volume AND relativePath = :path")
    abstract suspend fun setAlbumRank(volume: String, path: String, rank: Int)

    @Query("SELECT * FROM folder_pin ORDER BY sequence")
    abstract suspend fun folderPins(): List<FolderPinEntity>

    @Query("SELECT * FROM folder_shortcut ORDER BY sequence")
    abstract suspend fun shortcuts(): List<FolderShortcutEntity>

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
        SELECT DISTINCT p.mediaStoreId FROM media_pin AS p JOIN media_item AS m ON m.volumeName = p.volumeName AND m.kind = p.kind AND m.mediaStoreId = p.mediaStoreId AND m.dateAdded = p.dateAdded
        WHERE (p.scopeKind = 'TIMELINE' OR (m.volumeName = p.scopeVolume AND COALESCE(m.relativePath, '') = p.scopePath)) AND p.scopeKind = :scopeKind AND p.scopeVolume = :scopeVolume AND p.scopePath = :scopePath
          AND p.volumeName = :volume AND p.kind = :kind AND p.mediaStoreId IN (:ids)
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
        SELECT DISTINCT p.mediaStoreId FROM media_pin AS p JOIN media_item AS m ON m.volumeName = p.volumeName AND m.kind = p.kind AND m.mediaStoreId = p.mediaStoreId AND m.dateAdded = p.dateAdded
        WHERE p.volumeName = :volume AND p.kind = :kind AND p.mediaStoreId IN (:ids)
          AND (p.scopeKind = 'TIMELINE' OR (m.volumeName = p.scopeVolume AND COALESCE(m.relativePath, '') = p.scopePath))
    """)
    abstract suspend fun pinnedIds(volume: String, kind: MediaKind, ids: List<Long>): List<Long>

    @Query("DELETE FROM media_pin WHERE volumeName = :volume AND kind = :kind AND mediaStoreId IN (:ids)")
    abstract suspend fun deleteAllMediaPins(volume: String, kind: MediaKind, ids: List<Long>): Int

    @Query("SELECT EXISTS (SELECT 1 FROM media_pin)")
    abstract suspend fun hasMediaPins(): Boolean

    @Query("SELECT * FROM media_pin WHERE volumeName = :volume AND kind = :kind AND mediaStoreId = :id")
    abstract suspend fun mediaPinsOf(volume: String, kind: MediaKind, id: Long): List<MediaPinEntity>

    @Query("""
        SELECT COALESCE((SELECT pinned FROM album_pin WHERE volumeName = :volume AND relativePath = :path), :pinnedByDefault)
            OR EXISTS (SELECT 1 FROM folder_pin WHERE volumeName = :volume AND relativePath = :path)
            OR EXISTS (SELECT 1 FROM folder_shortcut WHERE volumeName = :volume AND relativePath = :path)
    """)
    protected abstract suspend fun directoryPinned(volume: String, path: String, pinnedByDefault: Boolean): Boolean

    open suspend fun directoryPinned(volume: String, path: String): Boolean =
        directoryPinned(volume, path, defaultAlbumPinRank(path) < PIN_RANK_BASE)

    @Query(PINNED_ROWS)
    abstract suspend fun pinnedRows(scopeKind: PinScopeKind, scopeVolume: String, scopePath: String): List<HiddenMediaRow>

    @Query(RECONCILED_PIN_CLEANUP)
    abstract suspend fun deleteReconciledPins(allVolumes: Boolean, volumes: List<String>): Int

    @Query("DELETE FROM media_pin WHERE scopeKind = :scopeKind AND scopeVolume = :scopeVolume AND scopePath = :scopePath AND volumeName = :volume AND kind = :kind AND mediaStoreId = :id AND dateAdded != :dateAdded")
    abstract suspend fun deleteStalePin(scopeKind: PinScopeKind, scopeVolume: String, scopePath: String, volume: String, kind: MediaKind, id: Long, dateAdded: Long): Int

    @Upsert abstract suspend fun upsertMediaPin(row: MediaPinEntity)

    @Query("DELETE FROM media_pin WHERE scopeKind = :scopeKind AND scopeVolume = :scopeVolume AND scopePath = :scopePath AND volumeName = :volume AND kind = :kind AND mediaStoreId = :id AND dateAdded = :dateAdded")
    abstract suspend fun deleteExactPin(scopeKind: PinScopeKind, scopeVolume: String, scopePath: String, volume: String, kind: MediaKind, id: Long, dateAdded: Long): Int

    @Query("SELECT * FROM media_pin WHERE scopeKind = :scopeKind AND scopeVolume = :scopeVolume AND scopePath = :scopePath ORDER BY sequence")
    abstract suspend fun scopePins(scopeKind: PinScopeKind, scopeVolume: String, scopePath: String): List<MediaPinEntity>
}
