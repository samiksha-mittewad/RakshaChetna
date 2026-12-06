package com.rakshachetna.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rakshachetna.app.ai.detection.DetectionAvailability
import com.rakshachetna.app.data.local.LocalPreferences
import com.rakshachetna.app.data.repository.TrustedContactsRepository
import com.rakshachetna.app.domain.model.Appearance
import com.rakshachetna.app.safetybrain.SafetyBrain
import com.rakshachetna.app.services.ForegroundMonitoringSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal class SafetyViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = LocalPreferences(application)
    private val contactsRepository = TrustedContactsRepository(preferences)
    private val session = ForegroundMonitoringSession(application, viewModelScope)
    private val theme = MutableStateFlow(preferences.appearance)

    val appearance = theme.asStateFlow()
    val contacts = contactsRepository.contacts
    val monitoring = session.monitoring
    val sensors = session.sensors
    val sensorSnapshots = session.snapshots
    val risk = SafetyBrain().assess(DetectionAvailability.NotIntegrated)
    val hasCompletedOnboarding get() = preferences.onboarded

    fun completeOnboarding() { preferences.onboarded = true }

    fun setAppearance(value: Appearance) {
        preferences.appearance = value
        theme.value = value
    }

    fun saveContact(id: String?, name: String, phone: String) = contactsRepository.save(id, name, phone)
    fun removeContact(id: String) = contactsRepository.remove(id)
    fun toggleMonitoring() = session.toggle()
    fun stopMonitoring() = session.stop()
    fun setLocationMonitoring(enabled: Boolean) = session.setLocation(enabled)
    fun setMicrophoneMonitoring(enabled: Boolean) = session.setMicrophone(enabled)

    override fun onCleared() = stopMonitoring()
}
