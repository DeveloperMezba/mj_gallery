package com.mudlej.mjgallery.library.db

import androidx.room.testing.MigrationTestHelper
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
    private val name = "library-v26-v27"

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
}
