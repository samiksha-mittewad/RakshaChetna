package com.rakshachetna.app.ai.detection

import com.rakshachetna.app.domain.model.ActivityPattern
import com.rakshachetna.app.domain.model.MotionVector
import com.rakshachetna.app.domain.model.Sample
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

internal data class MovementThresholds(
    val windowMillis: Long = 5_000,
    val minimumActivityMillis: Long = 2_500,
    val maximumGapMillis: Long = 250,
    val freeFallAcceleration: Double = 5.0,
    val impactAcceleration: Double = 24.0,
    val impactRise: Double = 9.0,
    val rotationRadPerSecond: Double = 2.4,
    val quietAccelerationDeviation: Double = 0.65,
    val quietRotation: Double = 0.8,
    val postImpactQuietMillis: Long = 650,
    val shakeDelta: Double = 5.5,
    val shakeReversals: Int = 3,
    val unusualAcceleration: Double = 18.0,
    val gravity: Double = 9.81
)

internal enum class MotionActivity(val pattern: ActivityPattern, val description: String) {
    Stationary(ActivityPattern.Stationary, "Phone appears stationary."),
    Walking(ActivityPattern.Walking, "Motion cadence resembles walking."),
    Running(ActivityPattern.Running, "Motion cadence resembles running."),
    Unclassified(ActivityPattern.Unclassified, "Phone movement does not match a supported activity pattern.")
}

internal data class MovementFeatures(
    val meanAcceleration: Double,
    val accelerationVariance: Double,
    val peakAcceleration: Double,
    val peakAngularVelocity: Double?,
    val inactive: Boolean?
)

internal data class MovementAnalysis(
    val features: MovementFeatures?,
    val activity: MotionActivity?,
    val possibleFall: Boolean?,
    val suddenShake: Boolean?,
    val unusualMovement: Boolean?,
    val fallImpactNanos: Long? = null,
    val abruptImpactNanos: Long? = null
)

internal class MovementDetector(private val thresholds: MovementThresholds = MovementThresholds()) {
    fun analyze(
        accelerometer: List<Sample<MotionVector>>,
        gyroscope: List<Sample<MotionVector>>,
        nowNanos: Long
    ): MovementAnalysis {
        val accel = recentSegment(accelerometer, nowNanos)
        if (accel.size < 5 || durationMillis(accel) < 500) {
            return MovementAnalysis(null, null, null, null, null)
        }
        val gyro = recentSegment(gyroscope, nowNanos)
        val hasGyro = gyro.size >= 5 && durationMillis(gyro) >= 500 &&
            absMillis(accel.last().elapsedNanos, gyro.last().elapsedNanos) <= 200
        val magnitudes = accel.map { it.value.magnitude }
        val average = magnitudes.average()
        val variance = magnitudes.sumOf { (it - average).pow(2) } / magnitudes.size
        val tail = accel.takeLastMillis(900)
        val inactive = if (hasGyro) isQuiet(tail, gyro.overlapping(tail), thresholds.postImpactQuietMillis) else null
        val features = MovementFeatures(
            average, variance, magnitudes.max(),
            if (hasGyro) gyro.maxOf { it.value.magnitude } else null, inactive
        )
        val complete = durationMillis(accel) >= thresholds.minimumActivityMillis
        val shake = if (complete) isShaking(accel.takeLastMillis(1_400)) else null
        val canAssessFall = complete && hasGyro && durationMillis(gyro) >= thresholds.minimumActivityMillis
        val impact = if (canAssessFall) findFallImpact(accel, gyro) else null
        val fall = if (canAssessFall) impact != null else null
        val activity = if (complete) classifyActivity(accel, inactive) else null
        val abruptImpact = accel.zipWithNext().lastOrNull { (before, after) ->
            (nowNanos - after.elapsedNanos) in 0..1_400_000_000 &&
                after.elapsedNanos - before.elapsedNanos <= 150_000_000 &&
                after.value.magnitude >= thresholds.impactAcceleration &&
                after.value.magnitude - before.value.magnitude >= thresholds.impactRise
        }?.second?.elapsedNanos
        val unusual = if (!complete) null else {
            val recent = accel.takeLastMillis(1_400)
            val repeatedFastMotion = recent.count { it.value.magnitude >= thresholds.unusualAcceleration } >= 3 &&
                features.accelerationVariance >= 12
            fall == true || shake == true || abruptImpact != null ||
                (repeatedFastMotion && activity != MotionActivity.Running && activity != MotionActivity.Walking)
        }
        return MovementAnalysis(features, activity, fall, shake, unusual, impact, abruptImpact)
    }

    private fun recentSegment(samples: List<Sample<MotionVector>>, now: Long): List<Sample<MotionVector>> {
        val window = samples.filter { (it.ageMillis(now) ?: Long.MAX_VALUE) <= thresholds.windowMillis }
        if (window.isEmpty() || (window.last().ageMillis(now) ?: Long.MAX_VALUE) > thresholds.maximumGapMillis) {
            return emptyList()
        }
        val lastGap = (1 until window.size).lastOrNull { index ->
            val step = window[index].elapsedNanos - window[index - 1].elapsedNanos
            step <= 0 || step > thresholds.maximumGapMillis * 1_000_000
        }
        return if (lastGap == null) window else window.subList(lastGap, window.size)
    }

    private fun findFallImpact(accel: List<Sample<MotionVector>>, gyro: List<Sample<MotionVector>>): Long? =
        accel.lastOrNull { impact ->
            val t = impact.elapsedNanos
            if (impact.value.magnitude < thresholds.impactAcceleration) return@lastOrNull false
            val low = accel.filter { t - it.elapsedNanos in 50_000_000..800_000_000 &&
                it.value.magnitude < thresholds.freeFallAcceleration }
            val lowInterval = low.zipWithNext().any { (first, second) ->
                second.elapsedNanos - first.elapsedNanos in 35_000_000..100_000_000
            }
            val rotated = gyro.any {
                absMillis(it.elapsedNanos, t) <= 250 && it.value.magnitude >= thresholds.rotationRadPerSecond
            }
            val tail = accel.filter { it.elapsedNanos - t in 200_000_000..1_250_000_000 }
            lowInterval && rotated && isQuiet(tail, gyro.overlapping(tail), thresholds.postImpactQuietMillis)
        }?.elapsedNanos

    private fun isQuiet(
        accel: List<Sample<MotionVector>>,
        gyro: List<Sample<MotionVector>>,
        minimumMillis: Long
    ): Boolean {
        if (durationMillis(accel) < minimumMillis || durationMillis(gyro) < minimumMillis - 100) return false
        val values = accel.map { it.value.magnitude }
        val mean = values.average()
        return abs(mean - thresholds.gravity) < 2 &&
            sqrt(values.sumOf { (it - mean).pow(2) } / values.size) <= thresholds.quietAccelerationDeviation &&
            gyro.all { it.value.magnitude <= thresholds.quietRotation }
    }

    private fun isShaking(samples: List<Sample<MotionVector>>): Boolean {
        var previous: MotionVector? = null
        var previousTime = 0L
        var reversals = 0
        for ((before, after) in samples.zipWithNext()) {
            val delta = MotionVector(
                after.value.x - before.value.x,
                after.value.y - before.value.y,
                after.value.z - before.value.z
            )
            if (delta.magnitude < thresholds.shakeDelta) continue
            val elapsed = after.elapsedNanos - previousTime
            if (elapsed < 90_000_000) continue
            val opposite = previous?.let {
                val dot = delta.x.toDouble() * it.x + delta.y.toDouble() * it.y + delta.z.toDouble() * it.z
                dot / (delta.magnitude * it.magnitude) < -0.6
            } == true
            reversals = if (opposite && elapsed <= 500_000_000) reversals + 1 else 0
            if (reversals >= thresholds.shakeReversals) return true
            previous = delta
            previousTime = after.elapsedNanos
        }
        return false
    }

    private fun classifyActivity(
        samples: List<Sample<MotionVector>>,
        inactive: Boolean?
    ): MotionActivity {
        if (inactive == true) return MotionActivity.Stationary
        val window = samples.takeLastMillis(3_200)
        val magnitudes = window.map { it.value.magnitude }
        val mean = magnitudes.average()
        val deviation = sqrt(magnitudes.sumOf { (it - mean).pow(2) } / magnitudes.size)
        val peaks = mutableListOf<Long>()
        for (i in 1 until window.lastIndex) {
            val t = window[i].elapsedNanos
            val value = magnitudes[i]
            if (value >= mean + 1.0 && value >= magnitudes[i - 1] && value > magnitudes[i + 1] &&
                (peaks.isEmpty() || t - peaks.last() >= 250_000_000)
            ) peaks += t
        }
        val intervals = peaks.zipWithNext { first, next -> (next - first) / 1_000_000.0 }
        if (intervals.size < 3) return MotionActivity.Unclassified
        val interval = intervals.average()
        val regular = intervals.all { abs(it - interval) <= min(170.0, interval * 0.3) }
        return when {
            regular && interval in 250.0..430.0 && deviation >= 2.1 -> MotionActivity.Running
            regular && interval in 400.0..900.0 && deviation >= 0.75 -> MotionActivity.Walking
            else -> MotionActivity.Unclassified
        }
    }

    private fun List<Sample<MotionVector>>.takeLastMillis(millis: Long): List<Sample<MotionVector>> =
        if (isEmpty()) this else filter { last().elapsedNanos - it.elapsedNanos <= millis * 1_000_000 }

    private fun List<Sample<MotionVector>>.overlapping(window: List<Sample<MotionVector>>): List<Sample<MotionVector>> =
        if (window.isEmpty()) emptyList() else filter { it.elapsedNanos in window.first().elapsedNanos..window.last().elapsedNanos }

    private fun durationMillis(samples: List<Sample<MotionVector>>): Long =
        if (samples.size < 2) 0 else (samples.last().elapsedNanos - samples.first().elapsedNanos) / 1_000_000

    private fun absMillis(first: Long, second: Long): Long = abs(first - second) / 1_000_000
}
