package com.mudlej.mjgallery.domain.media

sealed interface PinScope {
    data object Timeline : PinScope
    data class Directory(val volumeName: String, val relativePath: String) : PinScope
}

enum class PinnedChange { TRASH, HIDE, LOCK }

val MediaCollectionMembership.pinScope: PinScope?
    get() = when (this) {
        is MediaCollectionMembership.Timeline -> PinScope.Timeline
        is MediaCollectionMembership.Album -> PinScope.Directory(album.volumeName, album.relativePath)
        is MediaCollectionMembership.Folder -> PinScope.Directory(folder.volumeName, folder.relativePath)
        is MediaCollectionMembership.Pinned -> scope
        else -> null
    }
