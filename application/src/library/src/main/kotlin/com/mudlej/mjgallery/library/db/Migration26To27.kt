package com.mudlej.mjgallery.library.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_26_27 = object : Migration(26, 27) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `album_pin` (
                `volumeName` TEXT NOT NULL,
                `relativePath` TEXT NOT NULL,
                `pinned` INTEGER NOT NULL,
                `sequence` INTEGER NOT NULL,
                PRIMARY KEY(`volumeName`, `relativePath`)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `folder_pin` (
                `volumeName` TEXT NOT NULL,
                `relativePath` TEXT NOT NULL,
                `sequence` INTEGER NOT NULL,
                PRIMARY KEY(`volumeName`, `relativePath`)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `folder_shortcut` (
                `volumeName` TEXT NOT NULL,
                `relativePath` TEXT NOT NULL,
                `sequence` INTEGER NOT NULL,
                PRIMARY KEY(`volumeName`, `relativePath`)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `media_pin` (
                `scopeKind` TEXT NOT NULL,
                `scopeVolume` TEXT NOT NULL,
                `scopePath` TEXT NOT NULL,
                `volumeName` TEXT NOT NULL,
                `kind` TEXT NOT NULL,
                `mediaStoreId` INTEGER NOT NULL,
                `dateAdded` INTEGER NOT NULL,
                `sequence` INTEGER NOT NULL,
                PRIMARY KEY(`scopeKind`, `scopeVolume`, `scopePath`, `volumeName`, `kind`, `mediaStoreId`)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS `index_media_pin_scope_order`
            ON `media_pin` (`scopeKind`, `scopeVolume`, `scopePath`, `sequence`)
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS `index_media_pin_media`
            ON `media_pin` (`volumeName`, `kind`, `mediaStoreId`)
            """.trimIndent(),
        )
        db.execSQL(
            """
            UPDATE album_aggregate SET pinRank = CASE
                WHEN lower(rtrim(relativePath, '/')) = 'camera' OR lower(rtrim(relativePath, '/')) LIKE '%/camera' THEN 0
                WHEN lower(rtrim(relativePath, '/')) = 'screenshots' OR lower(rtrim(relativePath, '/')) LIKE '%/screenshots' THEN 1
                ELSE $UNPINNED_RANK
            END
            """.trimIndent(),
        )
        db.execSQL("DROP TRIGGER IF EXISTS `media_item_collection_insert`")
        db.execSQL("DROP TRIGGER IF EXISTS `media_item_collection_update`")
    }
}
