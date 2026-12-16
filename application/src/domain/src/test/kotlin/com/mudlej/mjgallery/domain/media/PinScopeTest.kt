package com.mudlej.mjgallery.domain.media

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class PinScopeTest {
    private val volume = "external_primary"

    @Test fun `loose media at the Folders root has no pin scope`() {
        assertNull(MediaCollectionMembership.Folder(FolderId(volume, "")).pinScope)
        assertEquals(PinScope.Directory(volume, "DCIM/"), MediaCollectionMembership.Folder(FolderId(volume, "DCIM/")).pinScope)
        assertEquals(PinScope.Directory(volume, "DCIM/Camera/"), MediaCollectionMembership.Album(AlbumId(volume, "DCIM/Camera/")).pinScope)
        assertEquals(PinScope.Timeline, MediaCollectionMembership.Timeline.pinScope)
    }

    @Test fun `Search, Hidden, Trash, Locked and Favorites have no pin scope`() {
        assertNull(MediaCollectionMembership.Search("cat").pinScope)
        assertNull(MediaCollectionMembership.Favorites.pinScope)
        assertNull(MediaCollectionMembership.Hidden().pinScope)
        assertNull(MediaCollectionMembership.Trash().pinScope)
        assertNull(MediaCollectionMembership.Locked.pinScope)
    }

    @Test fun `a pinned membership decodes from the identity it encodes`() {
        listOf(PinScope.Timeline, PinScope.Directory(volume, "DCIM/Camera/"), PinScope.Directory(volume, "")).forEach { scope ->
            val (scopeVolume, scopePath) = scope.identity
            assertEquals(MediaCollectionMembership.Pinned(scope), pinnedMembership(scopeVolume, scopePath))
        }
    }

    @Test fun `a pinned identity without a volume or with missing parts is rejected`() {
        assertNull(pinnedMembership(null, ""))
        assertNull(pinnedMembership("", null))
        assertNull(pinnedMembership("", "DCIM/"))
        assertNull(pinnedMembership(" ", "DCIM/"))
    }
}
