package com.mudlej.mjgallery.media

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ViewerZoomStepsTest {
    @Test fun `filling the screen is the larger of the two side ratios`() {
        assertEquals(1f, fillZoom(1080f, 2400f, 1080f, 2400f), 0.001f)
        assertEquals((2400f / 1080f) / 1.5f, fillZoom(1000f, 1500f, 1080f, 2400f), 0.001f)
        assertEquals(1.6f / 0.75f, fillZoom(1500f, 2000f, 2560f, 1600f), 0.001f)
        assertEquals(1f, fillZoom(0f, 100f, 1080f, 2400f))
    }

    @Test fun `a photo that already fills the screen keeps one zoom step`() {
        assertEquals(listOf(2f), doubleTapSteps(fill = 1.1f, target = 2f))
        assertEquals(2f, nextDoubleTapZoom(1f, fill = 1.1f, target = 2f))
        assertNull(nextDoubleTapZoom(2f, fill = 1.1f, target = 2f))
    }

    @Test fun `a photo with bars first fills the screen, then zooms further, then fits again`() {
        val fill = 2.13f
        assertEquals(listOf(fill, fill * 2f), doubleTapSteps(fill, target = 2f))
        assertEquals(fill, nextDoubleTapZoom(1f, fill, target = 2f))
        assertEquals(fill * 2f, nextDoubleTapZoom(fill, fill, target = 2f))
        assertNull(nextDoubleTapZoom(fill * 2f, fill, target = 2f))
    }

    @Test fun `the deeper step follows the double-tap setting and stays within the pinch limit`() {
        assertEquals(listOf(1.5f, 4.5f), doubleTapSteps(fill = 1.5f, target = 3f))
        assertEquals(listOf(3f, MAXIMUM_ZOOM), doubleTapSteps(fill = 3f, target = 4f))
        assertEquals(listOf(4f), doubleTapSteps(fill = 9f, target = 4f))
    }

    @Test fun `a pinched or panned zoom always has a next step`() {
        assertEquals(2f, nextDoubleTapZoom(1.4f, fill = 2f, target = 2f))
        assertEquals(4f, nextDoubleTapZoom(2.5f, fill = 2f, target = 2f))
        assertNull(nextDoubleTapZoom(6f, fill = 2f, target = 2f))
        assertNull(nextDoubleTapZoom(3f, fill = 1f, target = 2f))
    }

    @Test fun `single zoom ignores the bars unless it is set to fill the screen`() {
        assertEquals(listOf(3f), doubleTapSteps(fill = 2f, target = 3f, steps = false))
        assertEquals(listOf(2f), doubleTapSteps(fill = 2f, target = FILL_TARGET, steps = false))
        assertEquals(listOf(2f), doubleTapSteps(fill = 2f, target = FILL_TARGET, steps = true))
        assertEquals(2f, nextDoubleTapZoom(1f, fill = 2f, target = FILL_TARGET, steps = false))
        assertNull(nextDoubleTapZoom(2f, fill = 2f, target = FILL_TARGET, steps = false))
    }

    @Test fun `fill screen removes even thin bars and falls back to the normal zoom when there are none`() {
        assertEquals(listOf(1.1f), doubleTapSteps(fill = 1.1f, target = FILL_TARGET, steps = false))
        assertEquals(listOf(1.1f), doubleTapSteps(fill = 1.1f, target = FILL_TARGET, steps = true))
        assertEquals(listOf(DOUBLE_TAP_ZOOM), doubleTapSteps(fill = 1.02f, target = FILL_TARGET, steps = false))
        assertEquals(listOf(DOUBLE_TAP_ZOOM), doubleTapSteps(fill = 9f, target = FILL_TARGET, steps = false))
    }
}
