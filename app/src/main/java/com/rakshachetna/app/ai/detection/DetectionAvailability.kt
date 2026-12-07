package com.rakshachetna.app.ai.detection

import com.rakshachetna.app.domain.model.DetectionAvailability
import com.rakshachetna.app.domain.model.DetectionMethod
import com.rakshachetna.app.domain.model.DetectionResult
import com.rakshachetna.app.domain.model.DetectionType
import com.rakshachetna.app.domain.model.SignalSource

internal fun inactiveSensorDetections(): List<DetectionResult> = DetectionType.entries
    .filterNot { it == DetectionType.EmergencyText }
    .map { type ->
        val source = when (type) {
            DetectionType.AcousticEvent, DetectionType.SpeechDistress -> SignalSource.Microphone
            DetectionType.Context -> SignalSource.DeviceContext
            DetectionType.Fall -> SignalSource.MotionSensors
            else -> SignalSource.Accelerometer
        }
        DetectionResult(
            type, source,
            if (type == DetectionType.AcousticEvent) DetectionMethod.MLModel else DetectionMethod.Heuristic,
            DetectionAvailability.Inactive, null, "Start monitoring to collect this signal."
        )
    }
