package com.rakshachetna.app

import com.rakshachetna.app.domain.model.RiskLevel
import com.rakshachetna.app.safetybrain.RiskFrame
import java.time.Instant
import com.rakshachetna.app.domain.model.isValidContact
import com.rakshachetna.app.safetybrain.SafetyBrain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SafetyFoundationTest {
    @Test
    fun unavailableDetectionDoesNotProduceScoreOrSeverity() {
        val risk = SafetyBrain().assess(RiskFrame(Instant.EPOCH, 1_000_000, emptyList()))
        assertNull(risk.index)
        assertEquals(RiskLevel.UNASSESSED, risk.level)
    }

    @Test
    fun contactValidationAcceptsFormattedNumbersAndRejectsIncompleteInput() {
        assertTrue(isValidContact("Asha", "+91 12345 67890"))
        assertFalse(isValidContact(" ", "1234567"))
        assertFalse(isValidContact("Asha", "1234"))
        assertFalse(isValidContact("Asha", "1234567890123456"))
        assertFalse(isValidContact("Asha", "1234567 ext 9"))
    }
}
