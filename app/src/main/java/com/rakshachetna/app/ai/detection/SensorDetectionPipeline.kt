package com.rakshachetna.app.ai.detection

import com.rakshachetna.app.domain.model.DetectionAvailability
import com.rakshachetna.app.domain.model.DetectionDetail
import kotlin.math.sqrt
import com.rakshachetna.app.domain.model.DetectionMethod
import com.rakshachetna.app.domain.model.DetectionOutcome
import com.rakshachetna.app.domain.model.DetectionResult
import com.rakshachetna.app.domain.model.DetectionType
import com.rakshachetna.app.domain.model.MotionSensor
import com.rakshachetna.app.domain.model.MotionVector
import com.rakshachetna.app.domain.model.Sample
import com.rakshachetna.app.domain.model.SensorSnapshot
import com.rakshachetna.app.domain.model.SensorStatus
import com.rakshachetna.app.domain.model.SignalSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal class SensorDetectionPipeline {
    private val detector = MovementDetector()
    private val values = MutableStateFlow(inactiveSensorDetections())
    val results = values.asStateFlow()
    private var lastEvaluation = 0L

    fun update(
        snapshot: SensorSnapshot,
        motion: Map<MotionSensor, List<Sample<MotionVector>>>,
        sound: Sample<DetectionResult>?,
        force: Boolean = false
    ) {
        if (!force && snapshot.elapsedNanos - lastEvaluation < 400_000_000) return
        lastEvaluation = snapshot.elapsedNanos
        val analysis = detector.analyze(
            motion[MotionSensor.Accelerometer].orEmpty(),
            motion[MotionSensor.Gyroscope].orEmpty(),
            snapshot.elapsedNanos
        )
        val accel = snapshot.motion[MotionSensor.Accelerometer]?.status
        val gyro = snapshot.motion[MotionSensor.Gyroscope]?.status
        val accelAvailability = inputAvailability(accel)
        val fallAvailability = inputAvailability(accel, gyro)
        val activity = analysis.activity
        val activityResult = DetectionResult(
            DetectionType.Activity, SignalSource.Accelerometer, DetectionMethod.Heuristic,
            if (activity != null) DetectionAvailability.Available else accelAvailability,
            snapshot.capturedAt, activity?.description ?: "Waiting for a recent continuous motion window.",
            outcome = when (activity) {
                null -> null
                MotionActivity.Unclassified -> DetectionOutcome.Uncertain
                else -> DetectionOutcome.Observed
            },
            observedAtNanos = motion[MotionSensor.Accelerometer]?.lastOrNull()?.elapsedNanos
                ?.takeIf { activity != null } ?: snapshot.elapsedNanos,
            detail = DetectionDetail.Activity(
                activity?.pattern, analysis.features?.accelerationVariance?.let(::sqrt), analysis.features?.inactive,
                analysis.features?.peakAcceleration, analysis.features?.peakAngularVelocity
            )
        )
        values.value = listOf(
            activityResult,
            motionResult(snapshot, DetectionType.Fall, SignalSource.MotionSensors, analysis.possibleFall, fallAvailability,
                "Low acceleration, impact, rotation and a quiet interval matched. A phone drop can mimic this pattern.",
                "The full fall pattern did not match.", "A recent continuous window from both motion sensors is required.",
                analysis.fallImpactNanos?.let { DetectionDetail.Fall(it) }),
            motionResult(snapshot, DetectionType.Shake, SignalSource.Accelerometer, analysis.suddenShake, accelAvailability,
                "Several rapid reversals of phone acceleration matched.",
                "The shake pattern did not match.", "A recent continuous accelerometer window is required."),
            motionResult(snapshot, DetectionType.AbnormalMotion, SignalSource.Accelerometer, analysis.unusualMovement, accelAvailability,
                "An impact or unusual movement pattern matched. Its cause is unknown.",
                "The configured movement pattern did not match.", "A recent continuous accelerometer window is required."),
            motionResult(snapshot, DetectionType.Impact, SignalSource.Accelerometer,
                analysis.features?.let { analysis.abruptImpactNanos != null }, accelAvailability,
                "Abrupt phone impact. A phone drop alone is not a human fall.",
                "No abrupt impact in the recent window.", "A fresh accelerometer window is required.",
                analysis.abruptImpactNanos?.let { DetectionDetail.Fall(it) }),
            audioResult(snapshot, sound),
            analyzeContext(snapshot, activity)
        )
    }

    fun reset() {
        lastEvaluation = 0
        values.value = inactiveSensorDetections()
    }

    private fun inputAvailability(vararg status: SensorStatus?): DetectionAvailability =
        if (status.any { it == SensorStatus.Unavailable || it == SensorStatus.Error }) DetectionAvailability.Unavailable
        else DetectionAvailability.Waiting

    private fun motionResult(
        snapshot: SensorSnapshot,
        type: DetectionType,
        source: SignalSource,
        matched: Boolean?,
        missing: DetectionAvailability,
        positive: String,
        negative: String,
        absent: String,
        detail: DetectionDetail? = null
    ) = DetectionResult(
        type, source, DetectionMethod.Heuristic,
        if (matched == null) missing else DetectionAvailability.Available,
        snapshot.capturedAt,
        when (matched) {
            true -> positive
            false -> negative
            null -> absent
        },
        outcome = matched?.let { if (it) DetectionOutcome.Detected else DetectionOutcome.NotDetected },
        score = matched?.let { if (it) 1.0 else 0.0 },
        observedAtNanos = snapshot.elapsedNanos,
        detail = detail
    )

    private fun audioResult(snapshot: SensorSnapshot, sound: Sample<DetectionResult>?): DetectionResult {
        val (status, explanation) = when {
            !snapshot.microphoneEnabled ->
                DetectionAvailability.Inactive to "Enable microphone monitoring to run on-device YAMNet."
            sound?.value?.availability == DetectionAvailability.Unavailable -> return sound.value
            snapshot.microphone.status in setOf(
                SensorStatus.Error, SensorStatus.Unavailable, SensorStatus.Disabled, SensorStatus.PermissionRequired
            ) -> DetectionAvailability.Unavailable to "Microphone input is unavailable."
            sound?.ageMillis(snapshot.elapsedNanos)?.let { it <= 2_500 } == true -> return sound.value
            else -> DetectionAvailability.Waiting to "Waiting for a recent YAMNet audio window."
        }
        return DetectionResult(
            DetectionType.AcousticEvent, SignalSource.Microphone, DetectionMethod.MLModel,
            status, snapshot.capturedAt, explanation, observedAtNanos = snapshot.elapsedNanos
        )
    }
}
