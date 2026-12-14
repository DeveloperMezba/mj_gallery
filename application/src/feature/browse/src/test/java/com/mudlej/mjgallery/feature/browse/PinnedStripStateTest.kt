package com.mudlej.mjgallery.feature.browse

import arrow.core.left
import arrow.core.right
import com.mudlej.mjgallery.domain.media.MediaKey
import com.mudlej.mjgallery.domain.media.MediaKind
import com.mudlej.mjgallery.domain.media.MediaTile
import com.mudlej.mjgallery.domain.media.PinScope
import com.mudlej.mjgallery.library.TimelineReaderFailure
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PinnedStripStateTest {
    @Test fun `failure keeps the last good pins and records the cause until recovery`() {
        val key = requireNotNull(MediaKey.create("external", MediaKind.IMAGE, 1).getOrNull())
        val tile = MediaTile(key, "a.jpg", "image/jpeg", 1, 1, 0, 1, 1, 1, 1)
        val initial = PinnedStripState(scope = PinScope.Timeline)
        assertFalse(initial.loaded)
        val ready = reducePinnedStrip(initial, listOf(tile).right())
        val failed = reducePinnedStrip(ready, TimelineReaderFailure.DATABASE_IO.left())
        assertTrue(failed.loaded)
        assertEquals(listOf(tile), failed.items)
        assertEquals(TimelineReaderFailure.DATABASE_IO, failed.failure)
        val recovered = reducePinnedStrip(failed, emptyList<MediaTile>().right())
        assertEquals(emptyList<MediaTile>(), recovered.items)
        assertEquals(null, recovered.failure)
    }

    @Test fun `a failed read without the returned item falls back to the grid`() {
        val key = requireNotNull(MediaKey.create("external", MediaKind.IMAGE, 1).getOrNull())
        val tile = MediaTile(key, "a.jpg", "image/jpeg", 1, 1, 0, 1, 1, 1, 1)
        val scope = PinScope.Directory("external", "DCIM/Camera/")
        val failed = reducePinnedStrip(PinnedStripState(scope = scope), TimelineReaderFailure.DATABASE_IO.left())
        assertTrue(failed.lacks(scope, key))
        assertFalse(PinnedStripState(scope = scope).lacks(scope, key))
        assertFalse(failed.lacks(PinScope.Timeline, key))
        assertFalse(failed.lacks(scope, null))
        val cached = reducePinnedStrip(reducePinnedStrip(PinnedStripState(scope = scope), listOf(tile).right()),
            TimelineReaderFailure.DATABASE_IO.left())
        assertFalse(cached.lacks(scope, key))
    }

    @Test fun `the collapsed section shows at most three rows whatever the pin count`() {
        assertEquals(0, pinnedShownCount(0, 3, expanded = false))
        assertEquals(4, pinnedShownCount(4, 3, expanded = false))
        assertEquals(9, pinnedShownCount(200, 3, expanded = false))
        assertEquals(15, pinnedShownCount(200, 5, expanded = false))
        assertEquals(200, pinnedShownCount(200, 3, expanded = true))
    }

    @Test fun `resubscribing keeps the shown pins but marks them as not yet re-read`() {
        val key = requireNotNull(MediaKey.create("external", MediaKind.IMAGE, 1).getOrNull())
        val tile = MediaTile(key, "a.jpg", "image/jpeg", 1, 1, 0, 1, 1, 1, 1)
        val read = reducePinnedStrip(PinnedStripState(scope = PinScope.Timeline), listOf(tile).right())
        assertTrue(read.current)
        val resumed = resumedPinnedStrip(read, PinScope.Timeline)
        assertTrue(resumed.loaded)
        assertFalse(resumed.current)
        assertEquals(listOf(tile), resumed.items)
        val other = PinScope.Directory("external", "DCIM/Camera/")
        assertEquals(PinnedStripState(scope = other), resumedPinnedStrip(read, other))
        assertTrue(reducePinnedStrip(resumed, emptyList<MediaTile>().right()).current)
    }
}
