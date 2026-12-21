package com.mudlej.mjgallery.integration

import com.mudlej.mjgallery.domain.media.AlbumId
import com.mudlej.mjgallery.domain.navigation.RootDestination
import com.mudlej.mjgallery.navigation.AlbumKey
import com.mudlej.mjgallery.navigation.AppNavKey
import com.mudlej.mjgallery.navigation.RootKey

internal fun albumStack(shown: List<AppNavKey>, album: AlbumId): List<AppNavKey> = when {
    shown.lastOrNull() == AlbumKey(album) -> shown
    runCatching { NavigationRequest(shown + AlbumKey(album)) }.isSuccess -> shown + AlbumKey(album)
    else -> listOf(RootKey(RootDestination.ALBUMS), AlbumKey(album))
}

internal fun NavigationTransitionOwner.openAlbum(album: AlbumId) {
    val shown = state.shown
    val stack = albumStack(shown, album)
    if (stack == shown + AlbumKey(album)) push(AlbumKey(album)) else replace(stack)
}
