package com.rakshachetna.app.safetybrain

import com.rakshachetna.app.domain.model.DetectionAvailability
import com.rakshachetna.app.domain.model.DetectionResult

internal fun ageMillis(now: Long, then: Long): Long? =
    if (then <= 0 || then > now) null else (now - then) / 1_000_000

internal data class StampedDetection(val nanos: Long, val result: DetectionResult)

internal class ObservationWindow {
    private val samples = ArrayDeque<StampedDetection>()
    private var lastTimestamp = 0L
    var latest: StampedDetection? = null
        private set

    fun add(detection: StampedDetection) {
        if (detection.nanos <= lastTimestamp) return
        lastTimestamp = detection.nanos
        latest = detection
        if (detection.result.availability == DetectionAvailability.Inactive ||
            detection.result.availability == DetectionAvailability.Unavailable
        ) samples.clear()
        if (samples.size >= 32) samples.removeFirst()
        samples.addLast(detection)
    }

    fun clear() {
        samples.clear()
        lastTimestamp = 0L
        latest = null
    }

    fun expire(now: Long, maxAge: Long) {
        while (samples.firstOrNull()?.let { (ageMillis(now, it.nanos) ?: Long.MAX_VALUE) >= maxAge } == true) {
            samples.removeFirst()
        }
    }

    fun lastMatch(predicate: (DetectionResult) -> Boolean): StampedDetection? =
        samples.lastOrNull { it.result.availability == DetectionAvailability.Available && predicate(it.result) }

    fun hasMatchBefore(nanos: Long, ageRange: LongRange, predicate: (DetectionResult) -> Boolean): Boolean =
        samples.any {
            it.nanos < nanos && ageMillis(nanos, it.nanos) in ageRange &&
                it.result.availability == DetectionAvailability.Available && predicate(it.result)
        }

    fun persistent(end: StampedDetection, config: RiskConfiguration, maxGap: Long, predicate: (DetectionResult) -> Boolean): Boolean {
        var newest = end.nanos
        var count = 0
        for (sample in samples.asReversed()) {
            if (sample.nanos > end.nanos) continue
            if (sample.result.availability != DetectionAvailability.Available || !predicate(sample.result) ||
                (ageMillis(newest, sample.nanos) ?: Long.MAX_VALUE) > maxGap
            ) break
            count++
            if (count >= config.persistenceObservations &&
                (ageMillis(end.nanos, sample.nanos) ?: 0) >= config.persistenceMillis
            ) return true
            newest = sample.nanos
        }
        return false
    }
}
