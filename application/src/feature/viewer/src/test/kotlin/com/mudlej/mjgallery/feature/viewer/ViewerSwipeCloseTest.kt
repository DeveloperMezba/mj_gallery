package com.mudlej.mjgallery.feature.viewer

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ViewerSwipeCloseTest {
    @Test fun onlyAMostlyDownwardDragStartsASwipe() {
        assertTrue(swipeStartsDown(dx = 5f, dy = 20f))
        assertFalse(swipeStartsDown(dx = 0f, dy = -20f))
        assertFalse(swipeStartsDown(dx = 20f, dy = 20f))
        assertFalse(swipeStartsDown(dx = -30f, dy = 10f))
    }

    @Test fun aLongDragOrADownwardFlingCloses() {
        assertTrue(swipeCloses(offset = 130f, velocity = 0f, distance = 120f, minimumVelocity = 900f))
        assertTrue(swipeCloses(offset = 30f, velocity = 1200f, distance = 120f, minimumVelocity = 900f))
        assertFalse(swipeCloses(offset = 60f, velocity = 300f, distance = 120f, minimumVelocity = 900f))
        assertFalse(swipeCloses(offset = 0f, velocity = 1200f, distance = 120f, minimumVelocity = 900f))
    }

    @Test fun thePhotoShrinksUntilHalfTheScreenAndNeverMovesUp() {
        val state = ViewerSwipeState().apply { extent = 1000f }
        state.dragTo(-50f)
        assertEquals(0f, state.offset)
        assertEquals(1f, state.scale)
        state.dragTo(250f)
        assertEquals(0.5f, state.fraction)
        state.dragTo(900f)
        assertEquals(1f, state.fraction)
        assertEquals(0.85f, state.scale, 0.0001f)
    }
}
