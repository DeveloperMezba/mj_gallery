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

    @Test fun `the section height is bounded independently of pin count`() {
        assertEquals(0, pinnedVisibleRows(0, 3))
        assertEquals(1, pinnedVisibleRows(3, 3))
        assertEquals(2, pinnedVisibleRows(200, 3))
    }
}
