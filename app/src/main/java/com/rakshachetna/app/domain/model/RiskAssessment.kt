package com.rakshachetna.app.domain.model

import kotlinx.coroutines.flow.StateFlow
import java.time.Instant

internal enum class RiskLevel(val label: String) {
    UNASSESSED("Unassessed"), LOW("Low"), MEDIUM("Medium"), HIGH("High"), CRITICAL("Critical")
}

internal enum class RiskInput(val label: String) {
    Motion("Phone motion"), Acoustic("Microphone model"), EmergencyText("Emergency text"),
    Location("Location"), Time("Local time"), Connectivity("Internet validation"),
    Wearable("Wearable"), Geography("Verified map context")
}

internal enum class RiskAvailability(val label: String) {
    Available("Available"), Waiting("Waiting or stale"), Unavailable("Unavailable"),
    Inactive("Inactive"), TestOnly("Test input only")
}

internal enum class ResponseConnectivity { ValidatedInternet, UnvalidatedInternet, Unknown }

internal data class RiskContribution(val input: RiskInput, val points: Double, val explanation: String)
internal data class RiskAdjustment(val points: Double, val explanation: String)
internal data class RiskPoint(val timestamp: Instant, val level: RiskLevel, val index: Int?)

internal data class RiskAssessment(
    val level: RiskLevel,
    val index: Int?,
    val timestamp: Instant?,
    val contributingSignals: List<RiskContribution>,
    val contextualAdjustments: List<RiskAdjustment>,
    val coverage: Map<RiskInput, RiskAvailability>,
    val explanation: String,
    val previousLevel: RiskLevel,
    val limitations: List<String>,
    val lastLevelChange: String? = null,
    val responseConnectivity: ResponseConnectivity = ResponseConnectivity.Unknown,
    val evidenceNotes: List<String> = emptyList()
)

internal data class RiskSessionState(val assessment: RiskAssessment, val history: List<RiskPoint> = emptyList())

/** Normalized experimental severity supplied by a future verified source, never a probability. */
internal data class SupplementalRisk(val severity: Double, val observedAtNanos: Long)

internal interface WearableRiskSource {
    val risk: StateFlow<SupplementalRisk?>
}

internal interface GeographicalRiskSource {
    val risk: StateFlow<SupplementalRisk?>
}
