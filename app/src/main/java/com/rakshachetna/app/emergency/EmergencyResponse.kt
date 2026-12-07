package com.rakshachetna.app.emergency

import com.rakshachetna.app.domain.model.RiskLevel

internal class EmergencyResponse {
    private var latched = false
    fun observe(active: Boolean, optedIn: Boolean, foreground: Boolean, level: RiskLevel): Boolean {
        if (!active || !optedIn || level == RiskLevel.LOW || level == RiskLevel.UNASSESSED) {
            latched = false
            return false
        }
        if (!foreground || latched || level != RiskLevel.HIGH && level != RiskLevel.CRITICAL) return false
        latched = true
        return true
    }
}

internal enum class MessageHandoff { Requested, Unavailable, Failed }

internal fun requestMessage(launch: () -> Unit): MessageHandoff = try {
    launch()
    MessageHandoff.Requested
} catch (_: android.content.ActivityNotFoundException) {
    MessageHandoff.Unavailable
} catch (_: SecurityException) {
    MessageHandoff.Failed
}
