package com.rakshachetna.app.services

import com.rakshachetna.app.ai.detection.inactiveSensorDetections
import com.rakshachetna.app.domain.model.DetectionResult
import com.rakshachetna.app.domain.model.RiskSessionState
import com.rakshachetna.app.domain.model.SensorSnapshot
import com.rakshachetna.app.safetybrain.idleAssessment
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class MonitoringState(
    val status: MonitoringStatus = MonitoringStatus.Off,
    val snapshot: SensorSnapshot = SensorSnapshot(),
    val detections: List<DetectionResult> = inactiveSensorDetections(),
    val risk: RiskSessionState = RiskSessionState(idleAssessment()),
    val message: String? = null,
    val timeline: List<com.rakshachetna.app.domain.model.DiagnosticEvent> = emptyList()
)

internal class MonitoringStore {
    private val value = MutableStateFlow(MonitoringState())
    val state = value.asStateFlow()
    private var owner: Any? = null

    fun claim(token: Any): Boolean {
        if (owner != null) return false
        owner = token
        return true
    }

    fun publish(token: Any, state: MonitoringState) {
        if (owner === token) value.value = state
    }

    fun release(token: Any, message: String? = null) {
        if (owner !== token) return
        owner = null
        value.value = MonitoringState(message = message)
    }

    fun startupFailed(message: String) {
        if (owner == null) value.value = MonitoringState(message = message)
    }
}
