package com.rakshachetna.app

import com.rakshachetna.app.ai.detection.EmergencyTextClassifier
import com.rakshachetna.app.ai.detection.analyzeContext
import com.rakshachetna.app.domain.model.DetectionAvailability
import com.rakshachetna.app.domain.model.DetectionOutcome
import com.rakshachetna.app.domain.model.SensorSnapshot
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class EmergencyDetectionTest {
    private val classifier = EmergencyTextClassifier()
    private val at = Instant.EPOCH

    @Test fun directRequestsInThreeLanguages() {
        for (input in listOf("Please call the police!", "मुझे मदद चाहिए।", "मला वाचवा!")) {
            val result = classifier.classify(input, at)
            assertEquals(input, DetectionOutcome.Detected, result.outcome)
            assertEquals(1.0, result.score ?: -1.0, 0.0)
            assertNull(result.confidence)
        }
    }

    @Test fun ordinaryNegatedAndPracticeStatementsAreSuppressed() {
        for (input in listOf(
            "Please help me with my homework.",
            "I don't need help.",
            "मुझे मदद नहीं चाहिए।",
            "मला मदत नको.",
            "In a movie, someone is attacking me.",
            "How to say call the police?"
        )) assertEquals(input, DetectionOutcome.NotDetected, classifier.classify(input, at).outcome)
    }

    @Test fun genuineNegativeWordingAndIndependentEmergencyClausesStillMatch() {
        for (input in listOf(
            "I can't breathe.",
            "मैं सुरक्षित नहीं हूँ।",
            "श्वास घेता येत नाही.",
            "I do not need help here, but please call an ambulance."
        )) assertEquals(input, DetectionOutcome.Detected, classifier.classify(input, at).outcome)
    }

    @Test fun blankTextAndAbsentContextRemainUnknown() {
        val blank = classifier.classify("   ", at)
        assertEquals(DetectionAvailability.Waiting, blank.availability)
        assertNull(blank.score)
        val context = analyzeContext(SensorSnapshot(capturedAt = at), null)
        assertEquals(DetectionAvailability.Waiting, context.availability)
        assertTrue(context.explanation.contains("Location unknown"))
        assertTrue(context.explanation.contains("Area risk is unassessed"))
        assertNull(context.score)
    }
}
