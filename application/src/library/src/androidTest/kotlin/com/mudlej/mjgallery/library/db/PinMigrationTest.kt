package com.mudlej.mjgallery.library.db

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PinMigrationTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(),
        LibraryDatabase::class.java, emptyList(), FrameworkSQLiteOpenHelperFactory())
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "library-pin-migration"

    @After fun delete() { context.deleteDatabase(name) }

    @Test fun upgradeAddsPinTablesAndRanksOnlyCameraAndScreenshotsAsPinned() {
        helper.createDatabase(name, 26).use { db ->
            val albums = listOf("DCIM/Camera/" to 0, "Pictures/Screenshots/" to 1, "Download/" to 2)
            for ((path, rank) in albums) db.execSQL("""INSERT INTO album_aggregate (volumeName, relativePath, itemCount, pinRank,
                coverTimelineSortInstant, coverDateAddedSortValue, coverKind, coverMediaStoreId, coverMediaStoreIdSortValue)
                VALUES ('external_primary', '$path', 1, $rank, 1, 1, 'IMAGE', 1, 1)""")
            db.execSQL("CREATE TRIGGER media_item_collection_insert AFTER INSERT ON media_item BEGIN SELECT 1; END")
        }
        helper.runMigrationsAndValidate(name, 27, true, MIGRATION_26_27).use { db ->
            db.query("SELECT relativePath, pinRank FROM album_aggregate ORDER BY relativePath").use {
                it.moveToFirst()
                assertEquals(listOf("DCIM/Camera/", "0"), (0..1).map(it::getString))
                it.moveToNext()
                assertEquals(listOf("Download/", UNPINNED_RANK.toString()), (0..1).map(it::getString))
                it.moveToNext()
                assertEquals(listOf("Pictures/Screenshots/", "1"), (0..1).map(it::getString))
                assertFalse(it.moveToNext())
            }
            for (table in listOf("album_pin", "folder_pin", "folder_shortcut", "media_pin")) {
                db.query("SELECT COUNT(*) FROM $table").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
            }
            db.query("SELECT COUNT(*) FROM sqlite_master WHERE type = 'trigger' AND name = 'media_item_collection_insert'").use {
                it.moveToFirst()
                assertEquals(0, it.getInt(0))
            }
        }
    }

    @Test fun upgradeTo28SeedsTheSequenceFromEveryPinTableAndKeepsPins() {
        helper.createDatabase(name, 27).use { db ->
            db.execSQL("INSERT INTO album_pin VALUES ('external_primary', 'Pictures/A/', 1, 5)")
            db.execSQL("INSERT INTO folder_pin VALUES ('external_primary', 'Pictures/', 9)")
            db.execSQL("INSERT INTO folder_shortcut VALUES ('card', 'DCIM/', 2)")
            db.execSQL("INSERT INTO media_pin VALUES ('TIMELINE', '', '', 'external_primary', 'IMAGE', 7, 70, 3)")
            db.execSQL("CREATE TRIGGER media_item_collection_insert AFTER INSERT ON media_item BEGIN SELECT 1; END")
            db.execSQL("CREATE TRIGGER media_item_collection_update AFTER UPDATE ON media_item BEGIN SELECT 1; END")
        }
        helper.runMigrationsAndValidate(name, 28, true, MIGRATION_27_28).use { db ->
            db.query("SELECT singletonId, lastSequence FROM pin_sequence").use {
                assertEquals(1, it.count)
                it.moveToFirst()
                assertEquals(listOf(1L, 9L), listOf(it.getLong(0), it.getLong(1)))
            }
            for ((table, count) in listOf("album_pin" to 1, "folder_pin" to 1, "folder_shortcut" to 1, "media_pin" to 1)) {
                db.query("SELECT COUNT(*) FROM $table").use { it.moveToFirst(); assertEquals(count, it.getInt(0)) }
            }
            db.query("SELECT sequence FROM media_pin").use { it.moveToFirst(); assertEquals(3L, it.getLong(0)) }
            db.query("SELECT COUNT(*) FROM sqlite_master WHERE type = 'trigger'").use {
                it.moveToFirst()
                assertEquals(0, it.getInt(0))
            }
        }
    }

    @Test fun upgradeTo28SeedsFromWhicheverPinTableHoldsTheHighestSequence() {
        for (highest in 0 until 4) {
            val sequences = List(4) { if (it == highest) 40L + it else 1L + it }
            helper.createDatabase(name, 27).use { db ->
                db.execSQL("INSERT INTO album_pin VALUES ('external_primary', 'Pictures/A/', 1, ${sequences[0]})")
                db.execSQL("INSERT INTO folder_pin VALUES ('external_primary', 'Pictures/', ${sequences[1]})")
                db.execSQL("INSERT INTO folder_shortcut VALUES ('card', 'DCIM/', ${sequences[2]})")
                db.execSQL("INSERT INTO media_pin VALUES ('TIMELINE', '', '', 'external_primary', 'IMAGE', 7, 70, ${sequences[3]})")
            }
            helper.runMigrationsAndValidate(name, 28, true, MIGRATION_27_28).use { db ->
                db.query("SELECT lastSequence FROM pin_sequence WHERE singletonId = 1").use {
                    it.moveToFirst()
                    assertEquals("highest in table $highest", sequences.max(), it.getLong(0))
                }
            }
            context.deleteDatabase(name)
        }
    }

    @Test fun upgradeTo28FromEmptyPinsStartsTheSequenceAtZero() {
        helper.createDatabase(name, 27).close()
        helper.runMigrationsAndValidate(name, 28, true, MIGRATION_27_28).use { db ->
            db.query("SELECT lastSequence FROM pin_sequence WHERE singletonId = 1").use {
                it.moveToFirst()
                assertEquals(0L, it.getLong(0))
            }
        }
    }

    @Test fun upgradeFrom26To28KeepsARowInEveryTable() {
        val before = helper.createDatabase(name, 26).use { db ->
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
                rows(db, table)
            }
        }
        assertFalse(before.isEmpty())
        helper.runMigrationsAndValidate(name, 28, true, MIGRATION_26_27, MIGRATION_27_28).use { db ->
            for ((table, rows) in before) {
                if (table == "album_aggregate") continue
                assertEquals(table, rows, rows(db, table))
            }
            db.query("SELECT pinRank FROM album_aggregate").use {
                it.moveToFirst()
                assertEquals(UNPINNED_RANK, it.getInt(0))
            }
            db.query("SELECT lastSequence FROM pin_sequence").use { it.moveToFirst(); assertEquals(0L, it.getLong(0)) }
        }
    }

    private fun tables(db: SupportSQLiteDatabase): List<String> =
        db.query("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' " +
            "AND name NOT IN ('android_metadata', 'room_master_table') ORDER BY name").use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
        }

    private fun rows(db: SupportSQLiteDatabase, table: String): List<List<String?>> =
        db.query("SELECT * FROM `$table`").use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add((0 until cursor.columnCount).map { column ->
                        if (cursor.getType(column) == android.database.Cursor.FIELD_TYPE_BLOB) {
                            cursor.getBlob(column).joinToString(",")
                        } else {
                            cursor.getString(column)
                        }
                    })
                }
            }
        }
}
