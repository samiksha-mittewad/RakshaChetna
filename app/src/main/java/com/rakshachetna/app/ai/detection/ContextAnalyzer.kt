package com.rakshachetna.app.ai.detection

import com.rakshachetna.app.domain.model.DetectionAvailability
import com.rakshachetna.app.domain.model.DetectionDetail
import com.rakshachetna.app.domain.model.DetectionMethod
import com.rakshachetna.app.domain.model.DetectionOutcome
import com.rakshachetna.app.domain.model.DetectionResult
import com.rakshachetna.app.domain.model.DetectionType
import com.rakshachetna.app.domain.model.SensorSnapshot
import com.rakshachetna.app.domain.model.SensorStatus
import com.rakshachetna.app.domain.model.SignalSource

internal fun analyzeContext(snapshot: SensorSnapshot, activity: MotionActivity?): DetectionResult {
    val location = snapshot.location.sample?.value?.takeIf { snapshot.location.status == SensorStatus.Receiving }
    val device = snapshot.device?.takeIf {
        it.ageMillis(snapshot.elapsedNanos)?.let { age -> age <= 5_000 } == true
    }?.value
    val details = listOf(
        when {
            location?.gps == true -> "GPS fix available."
            location != null -> "Network location available."
            else -> "Location unknown."
        },
        when (device?.daytime) {
            true -> "Local daytime."
            false -> "Local nighttime."
            null -> "Local time unknown."
        },
        when (device?.internetValidated) {
            true -> "Internet validated by Android."
            false -> "Internet validation absent."
            null -> "Connectivity unknown."
        },
        activity?.description ?: "Movement context unknown.",
        "Area risk is unassessed."
    )
    val available = location != null || device != null || activity != null
    return DetectionResult(
        DetectionType.Context, SignalSource.DeviceContext, DetectionMethod.Heuristic,
        if (snapshot.capturedAt == null) DetectionAvailability.Inactive
        else if (available) DetectionAvailability.Available else DetectionAvailability.Waiting,
        snapshot.capturedAt, details.joinToString(" "),
        outcome = if (available) DetectionOutcome.Observed else null,
        observedAtNanos = snapshot.elapsedNanos,
        detail = DetectionDetail.Context(snapshot.location.status, device?.daytime, device?.internetValidated)
    )
}
