package com.rakshachetna.app.domain.model

import kotlinx.coroutines.flow.Flow
import java.time.Instant

internal enum class DetectionType(val title: String) {
    Activity("Phone activity"),
    Fall("Possible fall"),
    Shake("Sudden shake"),
    AbnormalMotion("Unusual movement"),
    AcousticEvent("Acoustic events"),
    EmergencyText("Emergency text"),
    SpeechDistress("Offline speech"),
    Impact("Abrupt phone impact"),
    Context("Device context")
}

internal enum class SignalSource { Accelerometer, MotionSensors, Microphone, ManualText, EmergencyTextInput, DeviceContext }
internal enum class DetectionMethod(val label: String) { Heuristic("Heuristic"), MLModel("ML model") }
internal enum class DetectionAvailability(val label: String) {
    Inactive("Inactive"), Waiting("Waiting for data"), Unavailable("Unavailable"), Available("Available")
}
internal enum class DetectionOutcome { Detected, NotDetected, Observed, Uncertain }

internal enum class ActivityPattern { Stationary, Walking, Running, Unclassified }
internal enum class AcousticPattern { Scream, Crying, OrdinaryVocalization }

internal sealed interface DetectionDetail {
    data class Activity(
        val pattern: ActivityPattern?,
        val accelerationDeviation: Double?,
        val phoneInactive: Boolean?,
        val peakAcceleration: Double? = null,
        val peakRotation: Double? = null
    ) : DetectionDetail

    data class Fall(val impactNanos: Long) : DetectionDetail
    data class Speech(val repeatedInUtterance: Boolean) : DetectionDetail
    data class Acoustic(val pattern: AcousticPattern, val top: List<LabelScore> = emptyList()) : DetectionDetail
    data class Context(
        val location: SensorStatus,
        val daytime: Boolean?,
        val internetValidated: Boolean?
    ) : DetectionDetail
}

internal data class DetectionResult(
    val type: DetectionType,
    val source: SignalSource,
    val method: DetectionMethod,
    val availability: DetectionAvailability,
    val timestamp: Instant?,
    val explanation: String,
    val outcome: DetectionOutcome? = null,
    val score: Double? = null,
    val confidence: Double? = null,
    val observedAtNanos: Long? = null,
    val detail: DetectionDetail? = null
)

// Future integrations supply actual measurements in beats per minute with monotonic timestamps.
internal interface HeartRateSource {
    val samples: Flow<Sample<Int>>
}
