package com.mudlej.mjgallery.library.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_27_28 = object : Migration(27, 28) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `pin_sequence` (
                `singletonId` INTEGER NOT NULL,
                `lastSequence` INTEGER NOT NULL,
                PRIMARY KEY(`singletonId`)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT OR REPLACE INTO `pin_sequence` (`singletonId`, `lastSequence`)
            SELECT 1, COALESCE(MAX(s), 0) FROM (
                SELECT MAX(sequence) AS s FROM album_pin
                UNION ALL SELECT MAX(sequence) FROM folder_pin
                UNION ALL SELECT MAX(sequence) FROM folder_shortcut
                UNION ALL SELECT MAX(sequence) FROM media_pin)
            """.trimIndent(),
        )
        db.execSQL("DROP TRIGGER IF EXISTS `media_item_collection_insert`")
        db.execSQL("DROP TRIGGER IF EXISTS `media_item_collection_update`")
    }
}
