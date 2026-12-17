package com.mudlej.mjgallery.library

import androidx.sqlite.db.SimpleSQLiteQuery
import com.mudlej.mjgallery.domain.media.MediaKey
import com.mudlej.mjgallery.domain.media.MediaSortField
import com.mudlej.mjgallery.domain.media.MediaTile
import com.mudlej.mjgallery.domain.media.PinScope
import com.mudlej.mjgallery.domain.media.TimelinePosition
import com.mudlej.mjgallery.library.db.NOT_HIDDEN_MEDIA
import com.mudlej.mjgallery.library.db.NOT_IN_HIDDEN_ALBUM
import com.mudlej.mjgallery.library.db.PINNED_VISIBLE_POSITIONAL
import com.mudlej.mjgallery.library.db.OrderedMediaDao
import com.mudlej.mjgallery.library.db.PinScopeKind
import com.mudlej.mjgallery.library.db.TimelineSql

internal class PinnedViewerRows(private val dao: OrderedMediaDao, scope: PinScope) {
    private val scopeArgs: List<Any> = when (scope) {
        PinScope.Timeline -> listOf(PinScopeKind.TIMELINE.name, "", "")
        is PinScope.Directory -> listOf(PinScopeKind.DIRECTORY.name, scope.volumeName, scope.relativePath)
    }

    suspend fun window(anchor: TimelinePosition, fallbacks: List<TimelinePosition>, revision: Long): ViewerWindow {
        val window = read(anchor, fallbacks, revision)
        return if (window.anchorMember && window.current == null && !pinned(anchor)) read(anchor, fallbacks, revision) else window
    }

    private suspend fun read(anchor: TimelinePosition, fallbacks: List<TimelinePosition>, revision: Long): ViewerWindow {
        val member = pinned(anchor)
        val renewed = if (member) null else visible(anchor.key)?.let { anchor.copy(dateAdded = it.dateAdded) }
        val gone = !member && renewed == null && !inLibrary(anchor.key)
        val center = if (member) anchor else renewed ?: fallbacks.firstOrNull { it.key != anchor.key && pinned(it) }
            ?: return ViewerWindow(emptyList(), null, emptyList(), 0, count(VISIBLE, emptyList()), revision, anchorMember = gone)
        val at = pinArgs(center)
        val current = visible(center.key)
        val after = rows("$VISIBLE AND p.sequence > $PIN_SEQUENCE ORDER BY p.sequence LIMIT $SIDE", at)
        return ViewerWindow(
            before = rows("$VISIBLE AND p.sequence < $PIN_SEQUENCE ORDER BY p.sequence DESC LIMIT $SIDE", at).asReversed(),
            current = current.takeUnless { gone },
            after = if (gone) listOfNotNull(current) + after else after,
            ordinal = count("$VISIBLE AND p.sequence < $PIN_SEQUENCE", at),
            count = count(VISIBLE, emptyList()),
            revision = revision,
            anchorMember = member || renewed != null || gone,
        )
    }

    private suspend fun inLibrary(key: MediaKey): Boolean = dao.count(SimpleSQLiteQuery(
        """SELECT COUNT(*) FROM media_item AS m
            CROSS JOIN access_state AS a ON a.singletonId = 1 AND a.phase = 'READY' AND a.accessEpoch = m.accessEpoch
            CROSS JOIN volume_checkpoint AS v ON v.volumeName = m.volumeName AND v.mounted = 1
              AND v.reconcileState = 'READY' AND v.committedAccessEpoch = a.accessEpoch
            WHERE m.volumeName = ? AND m.kind = ? AND m.mediaStoreId = ?
              AND ((m.kind = 'IMAGE' AND a.imageGrant != 'DENIED') OR (m.kind = 'VIDEO' AND a.videoGrant != 'DENIED'))
              $NOT_HIDDEN_MEDIA $NOT_IN_HIDDEN_ALBUM""",
        arrayOf<Any>(key.volumeName, key.kind.name, key.mediaStoreId),
    )) > 0

    private suspend fun visible(key: MediaKey): MediaTile? =
        rows("$VISIBLE AND p.volumeName = ? AND p.kind = ? AND p.mediaStoreId = ?", listOf(key.volumeName, key.kind.name, key.mediaStoreId))
            .firstOrNull()

    private suspend fun pinned(position: TimelinePosition) =
        dao.count(SimpleSQLiteQuery("SELECT COUNT(*) FROM media_pin AS q WHERE $PIN_ROW", pinArgs(position).toTypedArray())) > 0

    private fun pinArgs(position: TimelinePosition): List<Any> = scopeArgs +
        listOf(position.key.volumeName, position.key.kind.name, position.key.mediaStoreId, position.dateAdded)

    private suspend fun rows(where: String, args: List<Any>): List<MediaTile> =
        dao.rows(SimpleSQLiteQuery(COLUMNS + where, (scopeArgs + args).toTypedArray())).map { it.sorted(MediaSortField.DATE_TAKEN).media }

    private suspend fun count(where: String, args: List<Any>): Int =
        dao.count(SimpleSQLiteQuery("SELECT COUNT(*)$where", (scopeArgs + args).toTypedArray()))

    private companion object {
        const val SIDE = 12
        const val PIN_ROW = """q.scopeKind = ? AND q.scopeVolume = ? AND q.scopePath = ?
            AND q.volumeName = ? AND q.kind = ? AND q.mediaStoreId = ? AND q.dateAdded = ?"""
        const val PIN_SEQUENCE = "(SELECT q.sequence FROM media_pin AS q WHERE $PIN_ROW)"
        const val COLUMNS = """
            SELECT m.volumeName, m.kind, m.mediaStoreId, m.displayName, m.mimeType, m.width, m.height, m.durationMillis,
                   m.timelineInstant, m.dateAdded, ${TimelineSql.TILE_GENERATIONS}, '' AS nameSortKey"""
        const val VISIBLE = PINNED_VISIBLE_POSITIONAL
    }
}
