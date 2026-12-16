package com.mudlej.mjgallery.library

import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mudlej.mjgallery.domain.media.MediaKey
import com.mudlej.mjgallery.domain.media.MediaKind
import com.mudlej.mjgallery.domain.media.MediaSortField
import com.mudlej.mjgallery.domain.media.TimelineDirection
import com.mudlej.mjgallery.domain.media.TimelinePosition
import com.mudlej.mjgallery.domain.media.searchFold
import com.mudlej.mjgallery.library.db.AlbumSql
import com.mudlej.mjgallery.library.db.FavoritesSql
import com.mudlej.mjgallery.library.db.FolderSql
import com.mudlej.mjgallery.library.db.MEDIA_FAVORITE_INDEX
import com.mudlej.mjgallery.library.db.MediaScope
import com.mudlej.mjgallery.library.db.OrderedMediaSql
import com.mudlej.mjgallery.library.db.SearchSql
import com.mudlej.mjgallery.library.db.TimelineSql
import java.lang.reflect.Modifier
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FavoritesQueryPlanTest {
    private val fixture = TimelineReaderRoomFixture()
    private val database = fixture.database
    private val db get() = database.openHelper.writableDatabase

    @After fun close() = fixture.close()

    @Test fun favoriteReadsWalkThePartialIndexWithoutSorting(): Unit = runBlocking {
        publish()
        val sql = FavoritesSql(revision())
        val anchor = TimelinePosition(5_000L, 50L, key(5))
        for ((label, query) in listOf("count" to sql.count(), "ordinal" to sql.countBefore(anchor), "start" to sql.start(60),
            "after" to sql.after(anchor, 60), "atOrAfter" to sql.atOrAfter(anchor, 60), "before" to sql.before(anchor, 60))) {
            val plan = database.plan(query)
            assertTrue("$label $plan", plan.any { SEARCH_M.containsMatchIn(it) && MEDIA_FAVORITE_INDEX in it })
            assertFalse("$label $plan", plan.any { "TEMP B-TREE" in it || SCAN_M.containsMatchIn(it) })
        }
        val exact = database.plan(sql.exact(key(5)))
        assertTrue("$exact", exact.any { "sqlite_autoindex_media_item_1" in it || "PRIMARY KEY" in it })
    }

    @Test fun timelineAlbumFolderAndSearchPlansIgnoreTheFavoriteIndex(): Unit = runBlocking {
        publish()
        val queries = existingQueries()
        assertTrue(queries.size > 60)
        val withIndex = queries.mapValues { (_, query) -> database.plan(query) }
        withIndex.forEach { (label, plan) -> assertFalse("$label $plan", plan.any { MEDIA_FAVORITE_INDEX in it }) }
        db.execSQL("DROP INDEX $MEDIA_FAVORITE_INDEX")
        val without = queries.mapValues { (_, query) -> database.plan(query) }
        withIndex.forEach { (label, plan) -> assertEquals(label, without.getValue(label), plan) }
    }

    @Test fun aFavoriteOnlyUpdateLeavesTheCollectionProjectionAlone(): Unit = runBlocking {
        publish()
        val tables = listOf("album_aggregate", "folder_node", "folder_membership", "folder_sort_key")
        db.execSQL("CREATE TABLE projection_writes (tableName TEXT NOT NULL)")
        for (table in tables) for (operation in listOf("INSERT", "UPDATE", "DELETE")) {
            db.execSQL("CREATE TRIGGER probe_${table}_$operation AFTER $operation ON $table " +
                "BEGIN INSERT INTO projection_writes VALUES ('$table'); END")
        }
        val before = tables.associateWith(::dump)
        db.execSQL("UPDATE media_item SET isFavorite = 1 WHERE mediaStoreId = 5")
        db.execSQL("UPDATE media_item SET isFavorite = 1 WHERE mediaStoreId <= 40")
        assertEquals(0, writes())
        assertEquals(before, tables.associateWith(::dump))
        db.execSQL("UPDATE media_item SET nameSortKey = nameSortKey WHERE mediaStoreId = 5")
        assertTrue(writes() > 0)
        assertEquals(before, tables.associateWith(::dump))
    }

    private suspend fun existingQueries(): Map<String, SupportSQLiteQuery> {
        val revision = revision()
        val anchor = TimelinePosition(5_000L, 50L, key(5))
        return buildMap {
            for (holder in listOf(TimelineSql, AlbumSql, FolderSql)) {
                holder.javaClass.declaredFields.filter { Modifier.isStatic(it.modifiers) && Modifier.isPublic(it.modifiers) &&
                    it.type == String::class.java }.forEach { field ->
                    val sql = field.get(null) as String
                    if (sql.trimStart().startsWith("SELECT")) put("${holder.javaClass.simpleName}.${field.name}", SimpleSQLiteQuery(sql))
                }
            }
            val scopes = listOf(MediaScope(PRIMARY, "DCIM/Camera/"), MediaScope(PRIMARY, "", folderRoot = true), MediaScope.TIMELINE)
            for (scope in scopes) for (field in MediaSortField.entries) for (direction in TimelineDirection.entries) {
                if (scope.timeline && field != MediaSortField.DATE_ADDED) continue
                val sql = OrderedMediaSql(scope, field, direction, revision)
                val label = "ordered $scope $field $direction"
                listOf(sql.start(60), sql.end(60), sql.after(anchor, 60), sql.before(anchor, 60), sql.atOrAfter(anchor, 60),
                    sql.atOffset(30), sql.count(), sql.countBefore(anchor), sql.sectionStart(60), sql.sectionAfter(anchor, 60),
                    sql.exact(PRIMARY, MediaKind.IMAGE, 5)).forEachIndexed { index, query -> put("$label $index", query) }
            }
            val search = SearchSql(revision, searchFold("5"))
            listOf(search.count(), search.countBefore(anchor), search.start(60), search.after(anchor, 60), search.before(anchor, 60),
                search.exact(key(5))).forEachIndexed { index, query -> put("search $index", query) }
        }
    }

    private fun writes(): Int = db.query("SELECT COUNT(*) FROM projection_writes").use { it.moveToFirst(); it.getInt(0) }

    private fun dump(table: String): List<String> = db.query("SELECT * FROM $table").use { cursor ->
        buildList {
            while (cursor.moveToNext()) add((0 until cursor.columnCount).joinToString {
                if (cursor.getType(it) == android.database.Cursor.FIELD_TYPE_BLOB) cursor.getBlob(it).contentToString()
                else cursor.getString(it) ?: "null"
            })
        }
    }.sorted()

    private suspend fun publish() = fixture.publish((1L..120L).map { id ->
        fixture.staged(if (id % 5 == 0L) "card" else PRIMARY, if (id % 3 == 0L) MediaKind.VIDEO else MediaKind.IMAGE, id,
            id * 1_000L, id * 10L).copy(relativePath = PATHS[(id % PATHS.size).toInt()], isFavorite = id % 2 == 0L)
    })

    private suspend fun revision() = fixture.timeline.presentationSnapshot()!!.presentationRevision

    private fun key(id: Long): MediaKey = key(if (id % 5 == 0L) "card" else PRIMARY,
        if (id % 3 == 0L) MediaKind.VIDEO else MediaKind.IMAGE, id)

    private companion object {
        const val PRIMARY = "external_primary"
        val PATHS = listOf("DCIM/Camera/", "Pictures/Trips/2024/", "Download/")
    }
}

private val SEARCH_M = Regex("^SEARCH (TABLE \\w+ AS )?m USING")
private val SCAN_M = Regex("^SCAN (TABLE \\w+ AS )?m\\b")
