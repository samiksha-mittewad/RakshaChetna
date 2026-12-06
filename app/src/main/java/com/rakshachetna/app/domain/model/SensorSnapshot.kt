package com.rakshachetna.app.domain.model

import java.time.Instant
import java.time.ZonedDateTime
import kotlin.math.sqrt

internal data class Sample<T>(val value: T, val elapsedNanos: Long) {
    fun ageMillis(nowNanos: Long): Long? =
        if (elapsedNanos <= 0 || elapsedNanos > nowNanos) null else (nowNanos - elapsedNanos) / 1_000_000
}

internal data class Reading<T>(
    val status: SensorStatus,
    val sample: Sample<T>? = null
) {
    fun synchronizedAt(nowNanos: Long, maxAgeMillis: Long): Reading<T> {
        val reading = sample ?: return this
        val age = reading.ageMillis(nowNanos) ?: return Reading(SensorStatus.Error)
        return if (age > maxAgeMillis) Reading(SensorStatus.Stale, reading) else this
    }
}

internal data class MotionVector(val x: Float, val y: Float, val z: Float) {
    val magnitude: Double get() = sqrt(x.toDouble() * x + y.toDouble() * y + z.toDouble() * z)
}

internal data class Position(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float?,
    val speedMetersPerSecond: Float?,
    val time: Instant?,
    val gps: Boolean
)

internal data class AcousticFeatures(val rms: Double, val peak: Double, val zeroCrossingRate: Double)

internal data class DeviceContext(
    val internetValidated: Boolean?,
    val wifiConnected: Boolean?,
    val bluetooth: Reading<Boolean>,
    val batteryPercent: Int?,
    val charging: Boolean?,
    val localTime: ZonedDateTime
) {
    val daytime get() = localTime.hour in 6 until 18
}

internal data class SensorSnapshot(
    val capturedAt: Instant? = null,
    val elapsedNanos: Long = 0,
    val motion: Map<MotionSensor, Reading<MotionVector>> = emptyMap(),
    val history: Map<MotionSensor, List<Sample<MotionVector>>> = emptyMap(),
    val location: Reading<Position> = Reading(SensorStatus.Ready),
    val microphone: Reading<AcousticFeatures> = Reading(SensorStatus.Ready),
    val device: Sample<DeviceContext>? = null,
    val locationEnabled: Boolean = false,
    val microphoneEnabled: Boolean = false
)
