package com.mudlej.mjgallery.library.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

internal const val MEDIA_FAVORITE_INDEX = "index_media_item_favorite"

private const val FAVORITE_INDEX = "CREATE INDEX IF NOT EXISTS `$MEDIA_FAVORITE_INDEX` ON `media_item` (`isFavorite`, " +
    "`accessEpoch`, `timelineSortInstant`, `dateAddedSortValue`, `volumeName`, `kind`, `mediaStoreIdSortValue`) " +
    "WHERE `isFavorite` = 1"

internal fun installPartialFavoriteIndex(db: SupportSQLiteDatabase) {
    db.execSQL("DROP INDEX IF EXISTS `$MEDIA_FAVORITE_INDEX`")
    db.execSQL(FAVORITE_INDEX)
}

val MIGRATION_28_29 = object : Migration(28, 29) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.addColumn("media_item", "isFavorite", "INTEGER NOT NULL DEFAULT 0")
        db.addColumn("reconcile_staging", "isFavorite", "INTEGER NOT NULL DEFAULT 0")
        db.addColumn("volume_checkpoint", "favoritesPending", "INTEGER NOT NULL DEFAULT 0")
        db.execSQL("UPDATE `volume_checkpoint` SET `favoritesPending` = 1")
        db.execSQL(FAVORITE_INDEX)
        db.execSQL("DROP TRIGGER IF EXISTS `media_item_collection_insert`")
        db.execSQL("DROP TRIGGER IF EXISTS `media_item_collection_update`")
    }
}
