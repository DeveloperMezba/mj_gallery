package com.mudlej.mjgallery.feature.browse

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mudlej.mjgallery.domain.media.AlbumId
import com.mudlej.mjgallery.domain.media.MediaCollection
import com.mudlej.mjgallery.domain.media.MediaCollectionMembership
import com.mudlej.mjgallery.domain.media.MediaKey
import com.mudlej.mjgallery.domain.media.MediaKind
import com.mudlej.mjgallery.domain.media.MediaTile
import com.mudlej.mjgallery.domain.media.PinScope
import com.mudlej.mjgallery.domain.media.TimelinePosition
import com.mudlej.mjgallery.domain.media.ViewerReturnOutcome
import com.mudlej.mjgallery.domain.media.ViewerReturnReceipt
import com.mudlej.mjgallery.domain.media.ViewerReturnRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PinnedReturnTest {
    @get:Rule val compose = createComposeRule()

    private val album = AlbumId("external_primary", "DCIM/Camera/")
    private val scope = PinScope.Directory(album.volumeName, album.relativePath)
    private val albumGrid = MediaCollection(MediaCollectionMembership.Album(album))
    private val tile = tile(5)
    private val request = ViewerReturnRequest("return-1", MediaCollection(MediaCollectionMembership.Pinned(scope)),
        TimelinePosition(tile.timelineInstant, tile.dateAdded, tile.key))

    private var gridReturn: ViewerReturnRequest? = null
    private var receipt: ViewerReturnReceipt? = null
    private var shown: PinnedReturn? = null

    private fun show(strip: androidx.compose.runtime.State<PinnedStripState>, returning: ViewerReturnRequest? = request) {
        compose.setContent {
            shown = rememberPinnedReturn(returning, scope, strip.value, terminal = false, gridCollection = albumGrid,
                onGridReturn = { gridReturn = it }, onPlaced = { receipt = it })
        }
    }

    @Test fun unpinnedReturnedItemFallsBackToTheGridReturnInItsAlbum() {
        val strip = mutableStateOf(PinnedStripState(scope, loaded = true, items = listOf(tile(6)), current = true))
        show(strip)
        compose.waitUntil(5_000) { gridReturn != null }
        assertEquals(request.copy(collection = albumGrid), gridReturn)
        assertNull(receipt)
        assertNull(shown?.target)
    }

    @Test fun itemUnpinnedWhileReturningFallsBackToTheGrid() {
        val strip = mutableStateOf(PinnedStripState(scope, loaded = true, items = listOf(tile), current = true))
        show(strip)
        compose.waitUntil(5_000) { shown?.target != null }
        compose.runOnIdle { strip.value = strip.value.copy(items = emptyList()) }
        compose.waitUntil(5_000) { gridReturn != null }
        assertEquals(albumGrid, gridReturn?.collection)
        assertNull(receipt)
        compose.waitForIdle()
        assertNull(shown?.target)
    }

    @Test fun staleStripIsNotTrustedUntilItIsReadAgain() {
        val strip = mutableStateOf(PinnedStripState(scope, loaded = true, items = listOf(tile), current = false))
        show(strip)
        compose.waitForIdle()
        assertNull(shown?.target)
        assertNull(gridReturn)
        compose.runOnIdle { strip.value = strip.value.copy(items = emptyList(), current = true) }
        compose.waitUntil(5_000) { gridReturn != null }
        assertNull(receipt)
    }

    @Test fun placedReturnReportsPlacementAndGlowsTheTile() {
        val strip = mutableStateOf(PinnedStripState(scope, loaded = true, items = listOf(tile), current = true))
        show(strip)
        compose.waitUntil(5_000) { shown?.target != null }
        compose.runOnIdle { requireNotNull(shown?.target).place() }
        compose.waitUntil(5_000) { shown?.glowKey == tile.key }
        assertEquals(ViewerReturnReceipt(request.id, ViewerReturnOutcome.PLACED), receipt)
        assertNull(gridReturn)
        compose.waitUntil(5_000) { shown?.glowKey == null }
    }

    @Test fun nonPinnedReturnIsLeftToTheGrid() {
        val strip = mutableStateOf(PinnedStripState(scope, loaded = true, items = listOf(tile), current = true))
        show(strip, request.copy(collection = albumGrid))
        compose.waitForIdle()
        assertNull(shown?.target)
        assertNull(gridReturn)
        assertNull(receipt)
    }

    private fun tile(id: Long): MediaTile {
        val key = requireNotNull(MediaKey.create("external_primary", MediaKind.IMAGE, id).getOrNull())
        return MediaTile(key, "$id.jpg", "image/jpeg", 10, 10, 0, 1_000L * id, id, 1, 1)
    }
}
