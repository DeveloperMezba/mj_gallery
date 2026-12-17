package com.mudlej.mjgallery.library.db

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FavoriteMigrationTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(),
        LibraryDatabase::class.java, emptyList(), FrameworkSQLiteOpenHelperFactory())
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "library-favorite-migration"

    @After fun delete() { context.deleteDatabase(name) }

    @Test fun upgradeTo29AddsUnsetFavoritesMarksEveryVolumePendingAndDropsTheMediaTriggers() {
        helper.createDatabase(name, 28).use { db ->
            db.execSQL("""INSERT INTO media_item (volumeName, kind, mediaStoreId, relativePath, displayName, mimeType, width,
                height, durationMillis, timelineInstant, dateAdded, generationModified, size, accessEpoch, timelineSortInstant,
                dateAddedSortValue, mediaStoreIdSortValue, nameSortKey, dateTakenMillis, displayNameSearch)
                VALUES ('external_primary', 'IMAGE', 7, 'DCIM/Camera/', 'a.jpg', 'image/jpeg', 1, 1, 0, 10, 10, 3, 1, 1,
                9223372036854775797, 9223372036854775797, 9223372036854775800, 'a', NULL, 'a.jpg')""")
            for (volume in listOf("external_primary", "card")) {
                db.execSQL("INSERT INTO volume_checkpoint VALUES ('$volume', 'v1', 3, 1, 'READY', 1)")
            }
            db.execSQL("CREATE TRIGGER media_item_collection_insert AFTER INSERT ON media_item BEGIN SELECT 1; END")
            db.execSQL("CREATE TRIGGER media_item_collection_update AFTER UPDATE ON media_item BEGIN SELECT 1; END")
        }
        helper.runMigrationsAndValidate(name, 29, true, MIGRATION_28_29).use { db ->
            assertEquals(listOf("0"), column(db, "SELECT isFavorite FROM media_item"))
            assertEquals(listOf("1", "1"), column(db, "SELECT favoritesPending FROM volume_checkpoint ORDER BY volumeName"))
            assertEquals(emptyList<String>(), column(db, "SELECT name FROM sqlite_master WHERE type = 'trigger'"))
            assertPartialFavoriteIndex(db)
            db.execSQL("INSERT INTO reconcile_staging (runId, volumeName, kind, mediaStoreId, displayName, mimeType, width, " +
                "height, durationMillis, timelineInstant, dateAdded, generationModified, size, candidateAccessEpoch, seenInFinalFence) " +
                "VALUES ('r', 'external_primary', 'IMAGE', 8, 'b', 'image/jpeg', 1, 1, 0, 1, 1, 1, 1, 1, 0)")
            assertEquals(listOf("0"), column(db, "SELECT isFavorite FROM reconcile_staging"))
        }
    }

    @Test fun upgradeTo29KeepsARowInEveryTable() {
        val before = helper.createDatabase(name, 28).use { db ->
            tables(db).associateWith { table ->
                val columns = db.query("PRAGMA table_info(`$table`)").use { cursor ->
                    buildList { while (cursor.moveToNext()) add(cursor.getString(1) to cursor.getString(2).uppercase()) }
                }
                val values = columns.joinToString { (_, type) ->
                    when {
                        "INT" in type -> "1"
                        "BLOB" in type -> "x'01'"
                        "REAL" in type -> "1.5"
                        else -> "'v'"
                    }
                }
                db.execSQL("INSERT INTO `$table` (${columns.joinToString { "`${it.first}`" }}) VALUES ($values)")
                column(db, "SELECT * FROM `$table`")
            }
        }
        assertFalse(before.isEmpty())
        helper.runMigrationsAndValidate(name, 29, true, MIGRATION_28_29).use { db ->
            for ((table, rows) in before) {
                val after = column(db, "SELECT * FROM `$table`")
                when (table) {
                    "media_item", "reconcile_staging" -> assertEquals(table, rows + "0", after)
                    "volume_checkpoint" -> assertEquals(table, rows + "1", after)
                    else -> assertEquals(table, rows, after)
                }
            }
        }
    }

    @Test fun aFreshDatabaseHasThePartialIndexAndNoPendingFavorites() {
        val database = Room.databaseBuilder(context, LibraryDatabase::class.java, name)
            .addCallback(COLLECTION_PROJECTION_CALLBACK).addMigrations(*LIBRARY_MIGRATIONS).build()
        try {
            val db = database.openHelper.writableDatabase
            assertPartialFavoriteIndex(db)
            db.execSQL("INSERT INTO volume_checkpoint (volumeName, opaqueVersion, durableGeneration, mounted, reconcileState, " +
                "committedAccessEpoch) VALUES ('external_primary', 'v1', 1, 1, 'READY', 1)")
            assertEquals(listOf("0"), column(db, "SELECT favoritesPending FROM volume_checkpoint"))
        } finally {
            database.close()
        }
    }

    @Test fun reopeningAMigratedDatabaseRestoresTriggersThatSkipFavoriteOnlyUpdates() {
        helper.createDatabase(name, 28).close()
        helper.runMigrationsAndValidate(name, 29, true, MIGRATION_28_29).close()
        val database = Room.databaseBuilder(context, LibraryDatabase::class.java, name)
            .addCallback(COLLECTION_PROJECTION_CALLBACK).addMigrations(*LIBRARY_MIGRATIONS).build()
        try {
            val db = database.openHelper.writableDatabase
            val update = column(db, "SELECT sql FROM sqlite_master WHERE name = 'media_item_collection_update'").single()
            assertTrue(update, update.contains("AFTER UPDATE OF volumeName,"))
            assertFalse(update, update.substringBefore(" ON `media_item`").contains("isFavorite"))
            val mediaColumns = column(db, "SELECT name FROM pragma_table_info('media_item')").toSet() - "isFavorite" - "contentGeneration"
            assertEquals("Every media_item column except isFavorite and contentGeneration must refresh collections",
                mediaColumns, COLLECTION_COLUMNS.split(",").map(String::trim).toSet())
            assertPartialFavoriteIndex(db)
        } finally {
            database.close()
        }
    }

    private fun assertPartialFavoriteIndex(db: SupportSQLiteDatabase) {
        val sql = column(db, "SELECT sql FROM sqlite_master WHERE type = 'index' AND name = '$MEDIA_FAVORITE_INDEX'").single()
        assertTrue(sql, sql.endsWith("WHERE `isFavorite` = 1"))
    }

    private fun tables(db: SupportSQLiteDatabase): List<String> = column(db,
        "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' " +
            "AND name NOT IN ('android_metadata', 'room_master_table') ORDER BY name")

    private fun column(db: SupportSQLiteDatabase, sql: String): List<String> = db.query(sql).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                (0 until cursor.columnCount).forEach { column ->
                    add(if (cursor.getType(column) == android.database.Cursor.FIELD_TYPE_BLOB) cursor.getBlob(column)
                        .joinToString(",") else cursor.getString(column) ?: "null")
                }
            }
        }
    }
}
