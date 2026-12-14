package com.mudlej.mjgallery.library

import androidx.sqlite.db.SimpleSQLiteQuery
import com.mudlej.mjgallery.domain.media.AlbumId
import com.mudlej.mjgallery.domain.media.FolderId
import com.mudlej.mjgallery.domain.media.MediaKind
import com.mudlej.mjgallery.domain.media.PinScope
import com.mudlej.mjgallery.library.db.CAMERA_PIN_RANK
import com.mudlej.mjgallery.library.db.FolderSql
import com.mudlej.mjgallery.library.db.PinScopeKind
import com.mudlej.mjgallery.library.db.SCREENSHOTS_PIN_RANK
import com.mudlej.mjgallery.library.db.UNPINNED_RANK
import com.mudlej.mjgallery.library.db.defaultAlbumPinRank
import com.mudlej.mjgallery.library.db.manualAlbumPinRank
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PinOrderTest {
    private val volume = "external_primary"
    private val camera = "DCIM/Camera/"
    private val screenshots = "Pictures/Screenshots/"
    private val albumA = "Pictures/A/"
    private val albumB = "Pictures/B/"

    @Test fun insertTriggerRankEqualsRebuildRank() = runBlocking {
        val fixture = TimelineReaderRoomFixture()
        try {
            val rows = listOf(
                fixture.staged(volume, MediaKind.IMAGE, 1, 1_000L, 1L).copy(relativePath = camera),
                fixture.staged(volume, MediaKind.IMAGE, 2, 2_000L, 2L).copy(relativePath = screenshots),
                fixture.staged(volume, MediaKind.IMAGE, 3, 3_000L, 3L).copy(relativePath = albumA),
            )
            val epoch = fixture.publish(rows)
            val pins = RoomPins(fixture.database)
            pins.unpinAlbum(AlbumId(volume, camera))
            pins.pinAlbum(AlbumId(volume, albumB))
            val sql = fixture.database.openHelper.writableDatabase
            sql.execSQL("DELETE FROM media_item WHERE mediaStoreId = 1")
            listOf(4L to camera, 5L to albumB, 6L to "Other/Screenshots/", 7L to "Other/Camera/", 8L to "Other/Plain/", 9L to albumA)
                .forEach { (id, path) -> insert(sql, epoch, id, path) }
            val incremental = ranks(fixture)
            assertEquals(UNPINNED_RANK, incremental.getValue(camera))
            assertEquals(manualAlbumPinRank(fixture.database.pinDao().albumPin(volume, albumB)!!.sequence), incremental.getValue(albumB))
            assertEquals(SCREENSHOTS_PIN_RANK, incremental.getValue("Other/Screenshots/"))
            assertEquals(CAMERA_PIN_RANK, incremental.getValue("Other/Camera/"))
            assertEquals(UNPINNED_RANK, incremental.getValue("Other/Plain/"))
            assertEquals(UNPINNED_RANK, incremental.getValue(albumA))

            val current = sql.query("SELECT mediaStoreId, relativePath FROM media_item ORDER BY mediaStoreId").use { cursor ->
                buildList { while (cursor.moveToNext()) add(cursor.getLong(0) to cursor.getString(1)) }
            }
            fixture.publish(current.map { (id, path) ->
                fixture.staged(volume, MediaKind.IMAGE, id, id * 1_000L, id).copy(relativePath = path)
            })
            assertEquals(incremental, ranks(fixture))
        } finally { fixture.close() }
    }

    @Test fun kotlinDefaultRuleMatchesTheSqlRule() = runBlocking {
        val fixture = TimelineReaderRoomFixture()
        try {
            val paths = listOf(camera, "dcim/CAMERA", "Other/Camera/", "Cameras/", screenshots, "screenshots/", albumA, "")
            val epoch = fixture.publish(listOf(fixture.staged(volume, MediaKind.IMAGE, 1, 1_000L, 1L).copy(relativePath = albumB)))
            val sql = fixture.database.openHelper.writableDatabase
            paths.forEachIndexed { index, path -> insert(sql, epoch, 10L + index, path) }
            val ranks = ranks(fixture)
            paths.forEach { assertEquals(it, defaultAlbumPinRank(it), ranks.getValue(it)) }
        } finally { fixture.close() }
    }

    @Test fun sequencesGrowAcrossEveryPinKindAndAreNeverReused() = runBlocking {
        val fixture = TimelineReaderRoomFixture()
        try {
            val rows = (1L..3L).map { fixture.staged(volume, MediaKind.IMAGE, it, it * 1_000L, it).copy(relativePath = albumA) }
            fixture.publish(rows)
            val pins = RoomPins(fixture.database)
            val dao = fixture.database.pinDao()
            pins.pinFolder(FolderId(volume, albumA))
            pins.addShortcut(FolderId(volume, albumB))
            pins.pin(PinScope.Timeline, rows.map { key(volume, MediaKind.IMAGE, it.mediaStoreId) })
            pins.pinAlbum(AlbumId(volume, albumA))
            assertEquals(listOf(1L), dao.folderPins().map { it.sequence })
            assertEquals(listOf(2L), dao.shortcuts().map { it.sequence })
            assertEquals(listOf(3L, 4L, 5L), dao.scopePins(PinScopeKind.TIMELINE, "", "").map { it.sequence })
            assertEquals(6L, dao.albumPin(volume, albumA)!!.sequence)

            pins.unpinAlbum(AlbumId(volume, albumA))
            pins.unpinFolder(FolderId(volume, albumA))
            pins.pinFolder(FolderId(volume, albumA))
            assertEquals(listOf(7L), dao.folderPins().map { it.sequence })
            assertEquals(7L, dao.lastSequence())
        } finally { fixture.close() }
    }

    @Test fun folderChildCountsSkipThePinProbeOnLevelsWithoutPinnedChildren() = runBlocking {
        val fixture = TimelineReaderRoomFixture()
        try {
            fixture.publish(listOf(camera, albumA, albumB).mapIndexed { index, path ->
                fixture.staged(volume, MediaKind.IMAGE, index + 1L, (index + 1L) * 1_000L, index + 1L).copy(relativePath = path)
            })
            val revision = requireNotNull(fixture.database.albumDao().presentationSnapshot()).presentationRevision
            val folders = fixture.database.folderDao()
            val pins = RoomPins(fixture.database)
            suspend fun counts() = folders.childCount(revision, volume, "Pictures/") to
                folders.rootSections(revision).single().childCount

            assertEquals(2 to 2, counts())
            pins.pinFolder(FolderId(volume, camera))
            assertEquals(2 to 2, counts())
            pins.pinFolder(FolderId(volume, albumA))
            assertEquals(1 to 2, counts())
            pins.pinFolder(FolderId(volume, "DCIM/"))
            assertEquals(1 to 1, counts())

            val plan = fixture.database.query(
                SimpleSQLiteQuery("EXPLAIN QUERY PLAN ${FolderSql.CHILD_COUNT}", arrayOf<Any>(revision, volume, "Pictures/")),
            ).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) add(Triple(cursor.getInt(0), cursor.getInt(1), cursor.getString(3)))
                }
            }
            val byId = plan.associateBy { it.first }
            fun parentOf(alias: String) = plan.single { it.third.contains(" $alias ") || it.third.endsWith(" $alias") }
                .let { byId.getValue(it.second).third }
            assertTrue("$plan", parentOf("lp").contains("SUBQUERY") && !parentOf("lp").contains("CORRELATED"))
            assertTrue("$plan", parentOf("fp").contains("CORRELATED"))
        } finally { fixture.close() }
    }

    private fun insert(sql: androidx.sqlite.db.SupportSQLiteDatabase, epoch: Long, id: Long, path: String) {
        sql.execSQL(
            "INSERT INTO media_item (volumeName, kind, mediaStoreId, relativePath, displayName, mimeType, width, height, " +
                "durationMillis, timelineInstant, dateAdded, generationModified, size, accessEpoch, timelineSortInstant, " +
                "dateAddedSortValue, mediaStoreIdSortValue) VALUES (?, 'IMAGE', ?, ?, ?, 'image/jpeg', 1, 1, 0, ?, ?, 1, 1, ?, ?, ?, ?)",
            arrayOf<Any>(volume, id, path, "$id", id * 1_000L, id, epoch, id * 1_000L, id, id),
        )
    }

    private fun ranks(fixture: TimelineReaderRoomFixture): Map<String, Int> =
        fixture.database.query("SELECT relativePath, pinRank FROM album_aggregate", emptyArray()).use { cursor ->
            buildMap { while (cursor.moveToNext()) put(cursor.getString(0), cursor.getInt(1)) }
        }
}
