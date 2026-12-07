package com.rakshachetna.app

import com.rakshachetna.app.ui.screens.checkInSecondsRemaining
import org.junit.Assert.assertEquals
import org.junit.Test

class RiskFixtureTest {
    @Test fun checkInRoundsUpAndStopsAtZero() {
        val deadline = 20_100L
        assertEquals(20, checkInSecondsRemaining(deadline, 100))
        assertEquals(16, checkInSecondsRemaining(deadline, 4_500))
        assertEquals(1, checkInSecondsRemaining(deadline, 20_099))
        assertEquals(0, checkInSecondsRemaining(deadline, 20_100))
        assertEquals(0, checkInSecondsRemaining(deadline, 33_000))
    }
}
