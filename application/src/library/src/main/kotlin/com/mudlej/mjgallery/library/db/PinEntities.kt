package com.mudlej.mjgallery.library.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.mudlej.mjgallery.domain.media.MediaKind

enum class PinScopeKind { TIMELINE, DIRECTORY }

@Entity(tableName = "album_pin", primaryKeys = ["volumeName", "relativePath"])
data class AlbumPinEntity(
    val volumeName: String,
    val relativePath: String,
    val pinned: Boolean,
    val sequence: Long,
)

@Entity(tableName = "folder_pin", primaryKeys = ["volumeName", "relativePath"])
data class FolderPinEntity(
    val volumeName: String,
    val relativePath: String,
    val sequence: Long,
)

@Entity(tableName = "folder_shortcut", primaryKeys = ["volumeName", "relativePath"])
data class FolderShortcutEntity(
    val volumeName: String,
    val relativePath: String,
    val sequence: Long,
)

@Entity(tableName = "pin_sequence")
data class PinSequenceEntity(
    @PrimaryKey val singletonId: Int = 1,
    val lastSequence: Long,
)

@Entity(
    tableName = "media_pin",
    primaryKeys = ["scopeKind", "scopeVolume", "scopePath", "volumeName", "kind", "mediaStoreId"],
    indices = [
        Index(
            name = "index_media_pin_scope_order",
            value = ["scopeKind", "scopeVolume", "scopePath", "sequence"],
        ),
        Index(
            name = "index_media_pin_media",
            value = ["volumeName", "kind", "mediaStoreId"],
        ),
    ],
)
data class MediaPinEntity(
    val scopeKind: PinScopeKind,
    val scopeVolume: String,
    val scopePath: String,
    val volumeName: String,
    val kind: MediaKind,
    val mediaStoreId: Long,
    val dateAdded: Long,
    val sequence: Long,
)
