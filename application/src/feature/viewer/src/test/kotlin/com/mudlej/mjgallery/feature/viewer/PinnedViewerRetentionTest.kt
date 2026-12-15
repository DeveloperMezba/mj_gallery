package com.mudlej.mjgallery.feature.viewer

import com.mudlej.mjgallery.domain.media.MediaKey
import com.mudlej.mjgallery.domain.media.MediaKind
import com.mudlej.mjgallery.domain.media.MediaTile
import com.mudlej.mjgallery.library.ViewerWindow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PinnedViewerRetentionTest {
    private val all = (1L..50L).map(::tile)

    @Test
    fun `a kept item before the read window still counts in the position`() {
        val retention = PinnedViewerRetention()
        val opened = checkNotNull(retention.adjust(around(all, 19), all[19], emptyList(), 0, keep = true))
        val pinned = all - all[19]

        val kept = checkNotNull(retention.adjust(around(pinned, 19, anchorMember = false), all[19], pages(opened), opened.first, keep = true))
        assertEquals(19, kept.ordinal)
        assertEquals(50, kept.count)

        val later = checkNotNull(retention.adjust(around(pinned, 32), all[33], pages(kept), kept.first, keep = true))
        assertEquals(all[33], later.current)
        assertEquals(33, later.ordinal)
        assertEquals(50, later.count)

        val earlier = checkNotNull(retention.adjust(around(pinned, 4), all[4], pages(later), later.first, keep = true))
        assertEquals(4, earlier.ordinal)
    }

    @Test
    fun `an unpinned item read with no window keeps the position of the pages around it`() {
        val retention = PinnedViewerRetention()
        val opened = checkNotNull(retention.adjust(around(all, 19), all[19], emptyList(), 0, keep = true))
        val empty = ViewerWindow(emptyList(), null, emptyList(), 0, 49, 2, anchorMember = false)
        val kept = checkNotNull(retention.adjust(empty, all[19], pages(opened), opened.first, keep = true))
        assertEquals(all[19], kept.current)
        assertEquals(19, kept.ordinal)
    }

    @Test
    fun `many kept items before the read window all count in the position`() {
        val retention = PinnedViewerRetention()
        val all = (1L..80L).map(::tile)
        val pinned = all.toMutableList()
        var view = checkNotNull(retention.adjust(around(all, 0), all[0], emptyList(), 0, keep = true))
        for (i in 0 until 30) {
            pinned.remove(all[i])
            view = checkNotNull(retention.adjust(around(pinned, 0, anchorMember = false), all[i], pages(view), view.first, keep = true))
            assertEquals(i, view.ordinal)
            view = checkNotNull(retention.adjust(around(pinned, 0), all[i + 1], pages(view), view.first, keep = true))
            assertEquals(i + 1, view.ordinal)
        }
        val far = checkNotNull(retention.adjust(around(pinned, 20), all[50], pages(view), view.first, keep = true))
        assertEquals(all[50], far.current)
        assertEquals(50, far.ordinal)
        assertEquals(80, far.count)
    }

    private val ViewerWindow.first get() = ordinal - before.size

    private fun pages(window: ViewerWindow) =
        (window.before + listOfNotNull(window.current) + window.after).map { ViewerPage(it) }

    private fun around(list: List<MediaTile>, index: Int, anchorMember: Boolean = true) = ViewerWindow(
        before = list.subList((index - 12).coerceAtLeast(0), index),
        current = list[index],
        after = list.subList(index + 1, (index + 13).coerceAtMost(list.size)),
        ordinal = index,
        count = list.size,
        revision = 1,
        anchorMember = anchorMember,
    )

    private fun tile(id: Long) = MediaTile(
        MediaKey.create("external_primary", MediaKind.IMAGE, id).getOrNull()!!,
        "$id.jpg", "image/jpeg", 20, 30, 0, id * 1_000, id, 1, 100,
    )
}
