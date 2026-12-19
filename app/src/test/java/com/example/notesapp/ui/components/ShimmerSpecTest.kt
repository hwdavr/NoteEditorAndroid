package com.example.notesapp.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShimmerSpecTest {
    // note-editor#AC-103
    @Test
    fun sharedSweepKeepsHomeTimingAndTravel() {
        assertEquals(1400, SHIMMER_SWEEP_MILLIS)
        assertEquals(-300f, SHIMMER_START_PX, 0f)
        assertEquals(600f, SHIMMER_END_PX, 0f)
        assertEquals(180f, SHIMMER_BAND_PX, 0f)
    }

    // note-editor#AC-105
    @Test
    fun reducedMotionIsTheAnimatorSwitchBeingOff() {
        assertTrue(ReducedMotionReader { false }.isReduced())
        assertFalse(ReducedMotionReader { true }.isReduced())
    }
}
