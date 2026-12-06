package com.rakshachetna.app.safetybrain

import com.rakshachetna.app.domain.model.SupplementalRisk

internal class SupplementalTrack {
    private var latest: SupplementalRisk? = null
    private var lastTimestamp = 0L

    fun update(observation: SupplementalRisk?, now: Long, ttl: Long): SupplementalRisk? {
        if (observation == null) latest = null
        else if (observation.observedAtNanos > lastTimestamp && observation.severity in 0.0..1.0 &&
            (ageMillis(now, observation.observedAtNanos) ?: Long.MAX_VALUE) < ttl
        ) {
            latest = observation
            lastTimestamp = observation.observedAtNanos
        }
        return latest?.takeIf { (ageMillis(now, it.observedAtNanos) ?: Long.MAX_VALUE) < ttl }
    }

    fun clear() {
        latest = null
        lastTimestamp = 0L
    }
}
