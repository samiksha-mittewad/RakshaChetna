package com.rakshachetna.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rakshachetna.app.ai.detection.EmergencyTextClassifier
import com.rakshachetna.app.domain.model.DetectionResult
import com.rakshachetna.app.data.local.LocalPreferences
import com.rakshachetna.app.data.repository.TrustedContactsRepository
import com.rakshachetna.app.domain.model.Appearance
import com.rakshachetna.app.services.SafetyMonitoringService
import com.rakshachetna.app.services.MonitoringStatus
import com.rakshachetna.app.sensors.OptionalSensor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.Instant

internal class SafetyViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = LocalPreferences(application)
    private val contactsRepository = TrustedContactsRepository(preferences)
    val monitoringState = SafetyMonitoringService.state
    private val theme = MutableStateFlow(preferences.appearance)
    private val textClassifier = EmergencyTextClassifier()
    private val textResult = MutableStateFlow<DetectionResult?>(null)

    val detections = combine(monitoringState, textResult) { live, manual ->
        if (manual == null) live.detections else live.detections + manual
    }.stateIn(viewModelScope, SharingStarted.Eagerly, monitoringState.value.detections)

    fun classifyEmergencyText(text: String) {
        val result = textClassifier.classify(text.take(500), Instant.now())
        textResult.value = result
        SafetyMonitoringService.setManualText(result)
    }

    fun clearTextDetection() {
        textResult.value = null
        SafetyMonitoringService.setManualText(null)
    }

    val appearance = theme.asStateFlow()
    val contacts = contactsRepository.contacts
    val hasCompletedOnboarding get() = preferences.onboarded

    fun completeOnboarding() { preferences.onboarded = true }

    fun setAppearance(value: Appearance) {
        preferences.appearance = value
        theme.value = value
    }

    fun saveContact(id: String?, name: String, phone: String) = contactsRepository.save(id, name, phone)
    fun removeContact(id: String) = contactsRepository.remove(id)
    fun toggleMonitoring() {
        val app = getApplication<Application>()
        if (monitoringState.value.status == MonitoringStatus.Listening) SafetyMonitoringService.stop(app)
        else SafetyMonitoringService.start(app)
    }

    fun setLocationMonitoring(enabled: Boolean) { SafetyMonitoringService.change(OptionalSensor.Location, enabled) }
    fun setMicrophoneMonitoring(enabled: Boolean) { SafetyMonitoringService.change(OptionalSensor.Microphone, enabled) }
}

