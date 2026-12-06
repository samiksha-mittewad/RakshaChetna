package com.rakshachetna.app.safetybrain

import com.rakshachetna.app.domain.model.GeographicalRiskSource
import com.rakshachetna.app.domain.model.RiskPoint
import com.rakshachetna.app.domain.model.RiskSessionState
import com.rakshachetna.app.domain.model.WearableRiskSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant

internal class RiskMonitor(
    private val brain: SafetyBrain = SafetyBrain(),
    private val wearable: WearableRiskSource? = null,
    private val geography: GeographicalRiskSource? = null
) {
    private val mutableState = MutableStateFlow(RiskSessionState(idleAssessment()))
    val state = mutableState.asStateFlow()
    private var lastHistoryNanos = 0L

    fun update(frame: RiskFrame) {
        val previous = mutableState.value
        val latest = brain.assess(frame.copy(wearable = wearable?.risk?.value ?: frame.wearable, geography = geography?.risk?.value ?: frame.geography))
        if (latest === previous.assessment) return
        val append = previous.history.isEmpty() || latest.level != previous.assessment.level ||
            (ageMillis(frame.elapsedNanos, lastHistoryNanos) ?: 0) >= 1_000
        val history = if (append) {
            lastHistoryNanos = frame.elapsedNanos
            (previous.history + RiskPoint(frame.timestamp, latest.level, latest.index)).takeLast(120)
        } else previous.history
        mutableState.value = RiskSessionState(latest, history)
    }

    fun stop(at: Instant) {
        lastHistoryNanos = 0
        mutableState.value = RiskSessionState(brain.stop(at))
    }
}
