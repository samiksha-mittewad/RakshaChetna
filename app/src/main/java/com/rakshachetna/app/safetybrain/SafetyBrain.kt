package com.rakshachetna.app.safetybrain

import com.rakshachetna.app.ai.detection.DetectionAvailability

internal data class RiskAssessment(val score: Int?, val severity: String?)

internal class SafetyBrain {
    fun assess(detection: DetectionAvailability): RiskAssessment = when (detection) {
        DetectionAvailability.NotIntegrated -> RiskAssessment(score = null, severity = null)
    }
}
