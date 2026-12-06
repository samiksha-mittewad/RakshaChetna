package com.rakshachetna.app

import com.rakshachetna.app.ai.detection.DetectionAvailability
import com.rakshachetna.app.domain.model.isValidContact
import com.rakshachetna.app.safetybrain.SafetyBrain
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SafetyFoundationTest {
    @Test
    fun unavailableDetectionDoesNotProduceScoreOrSeverity() {
        val risk = SafetyBrain().assess(DetectionAvailability.NotIntegrated)
        assertNull(risk.score)
        assertNull(risk.severity)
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
