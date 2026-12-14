package com.mudlej.mjgallery.feature.browse

import com.mudlej.mjgallery.domain.media.MediaKey
import com.mudlej.mjgallery.domain.media.MediaKind
import com.mudlej.mjgallery.domain.media.MediaTile
import com.mudlej.mjgallery.domain.media.TimelineDirection
import com.mudlej.mjgallery.domain.media.TimelinePageItem
import com.mudlej.mjgallery.domain.media.TimelinePosition
import com.mudlej.mjgallery.domain.media.TimelineQuery
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TimelineViewportDemandPolicyTest {
    @Test
    fun `a viewport inside the loaded window asks for nothing`() {
        assertNull(timelineViewportDemand(100, 140, 90..149) { true })
    }

    @Test
    fun `a viewport overlapping the loaded window leaves its edges to paging`() {
        assertNull(timelineViewportDemand(40, 229, 105..164) { false })
        assertNull(timelineViewportDemand(150, 300, 90..160) { false })
    }

    @Test
    fun `a viewport with nothing loaded asks for its middle`() {
        assertEquals(400, timelineViewportDemand(300, 500, 90..149) { false })
        assertEquals(40, timelineViewportDemand(0, 80, 200..259) { false })
        assertEquals(15, timelineViewportDemand(10, 20, null) { false })
    }

    @Test
    fun `failed paging reopens even an overlapping viewport`() {
        assertEquals(100, timelineViewportDemand(50, 150, 90..149) { true })
    }

    @Test
    fun `no viewport wider than one window keeps reopening`() {
        val total = 5_000
        for (span in listOf(1, 30, 59, 60, 61, 90, 120, 160, 200, 290)) {
            for (lowest in listOf(0, 17, 1_000, total - span)) {
                val highest = lowest + span - 1
                var loaded: IntRange? = 2_000..2_059
                var opens = 0
                repeat(4) {
                    val demanded = timelineViewportDemand(lowest, highest, loaded) { false } ?: return@repeat
                    opens++
                    loaded = window(demanded, total)
                }
                assertTrue(opens <= 1, "span $span at $lowest reopened $opens times")
                val shown = requireNotNull(loaded)
                assertTrue(shown.first <= highest && shown.last >= lowest, "span $span at $lowest shows no loaded tile")
            }
        }
    }

    @Test
    fun `loaded ordinals follow the first and last media of the layout`() {
        val layout = TimelineLocalLayout(
            (300 until 360).map { TimelinePagingItem(GENERATION, item(it, startsDay = it % 40 == 0)) },
            7,
            GENERATION,
            5_000,
        )
        assertEquals(300..359, layout.loadedOrdinals())
    }

    @Test
    fun `the open window is the reader's deep page`() {
        assertEquals(60, TIMELINE_OPEN_WINDOW_ITEMS)
    }

    private fun window(center: Int, total: Int): IntRange {
        val start = (center - TIMELINE_OPEN_WINDOW_ITEMS / 2).coerceIn(0, total - TIMELINE_OPEN_WINDOW_ITEMS)
        return start until start + TIMELINE_OPEN_WINDOW_ITEMS
    }

    private fun item(ordinal: Int, startsDay: Boolean): TimelinePageItem {
        val key = requireNotNull(MediaKey.create("external_primary", MediaKind.IMAGE, ordinal + 1L).getOrNull())
        val tile = MediaTile(key, "$ordinal", "image/jpeg", 10, 10, 0, 10_000L - ordinal, 1, 1, 1)
        return TimelinePageItem(tile, TimelinePosition(tile.timelineInstant, 1, key), ordinal, 7, 20L - ordinal / 40, startsDay)
    }

    private companion object {
        val GENERATION = TimelineGenerationIdentity(1, TimelineQuery(TimelineDirection.NEWEST_FIRST, "UTC"))
    }
}
