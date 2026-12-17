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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ContentGenerationMigrationTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(),
        LibraryDatabase::class.java, emptyList(), FrameworkSQLiteOpenHelperFactory())
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "library-content-generation-migration"

    @After fun delete() { context.deleteDatabase(name) }

    @Test fun upgradeTo30KeepsEveryRowAndLeavesTheContentGenerationUnset() {
        val before = helper.createDatabase(name, 29).use { db ->
            db.execSQL("""INSERT INTO media_item (volumeName, kind, mediaStoreId, relativePath, displayName, mimeType, width,
                height, durationMillis, timelineInstant, dateAdded, generationModified, size, accessEpoch, timelineSortInstant,
                dateAddedSortValue, mediaStoreIdSortValue, nameSortKey, dateTakenMillis, displayNameSearch, isFavorite)
                VALUES ('external_primary', 'IMAGE', 7, 'DCIM/Camera/', 'a.jpg', 'image/jpeg', 1, 1, 0, 10, 10, 3, 1, 1,
                9223372036854775797, 9223372036854775797, 9223372036854775800, 'a', NULL, 'a.jpg', 1)""")
            tables(db).associateWith { column(db, "SELECT * FROM `$it`") }
        }
        helper.runMigrationsAndValidate(name, 30, true, MIGRATION_29_30).use { db ->
            for ((table, rows) in before) {
                val after = column(db, "SELECT * FROM `$table`")
                assertEquals(table, if (table == "media_item") rows + "null" else rows, after)
            }
            assertEquals(listOf("3", "3"), column(db,
                "SELECT generationModified, IFNULL(contentGeneration, generationModified) FROM media_item"))
        }
    }

    @Test fun aFreshDatabaseLeavesTheCollectionTriggerOffTheContentGeneration() {
        val database = Room.databaseBuilder(context, LibraryDatabase::class.java, name)
            .addCallback(COLLECTION_PROJECTION_CALLBACK).addMigrations(*LIBRARY_MIGRATIONS).build()
        try {
            val db = database.openHelper.writableDatabase
            val update = column(db, "SELECT sql FROM sqlite_master WHERE name = 'media_item_collection_update'").single()
            assertFalse(update, update.substringBefore(" ON `media_item`").contains("contentGeneration"))
        } finally {
            database.close()
        }
    }

    private fun tables(db: SupportSQLiteDatabase): List<String> = column(db,
        "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' " +
            "AND name NOT IN ('android_metadata', 'room_master_table') ORDER BY name")

    private fun column(db: SupportSQLiteDatabase, sql: String): List<String> = db.query(sql).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                (0 until cursor.columnCount).forEach { add(cursor.getString(it) ?: "null") }
            }
        }
    }
}
