package com.rakshachetna.app

import com.rakshachetna.app.domain.model.RiskLevel
import com.rakshachetna.app.emergency.EmergencyResponse
import com.rakshachetna.app.emergency.MessageHandoff
import com.rakshachetna.app.emergency.requestMessage
import org.junit.Assert.*
import org.junit.Test

class EmergencyResponseTest {
    @Test fun explicitOptInAndForegroundAreRequired() {
        val coordinator = EmergencyResponse()
        assertFalse(coordinator.observe(true, false, true, RiskLevel.CRITICAL))
        assertFalse(coordinator.observe(true, true, false, RiskLevel.CRITICAL))
        assertFalse(coordinator.observe(true, true, true, RiskLevel.MEDIUM))
        assertTrue(coordinator.observe(true, true, true, RiskLevel.HIGH))
    }

    @Test fun dismissedEpisodeDoesNotRetriggerUntilRiskClears() {
        val coordinator = EmergencyResponse()
        assertTrue(coordinator.observe(true, true, true, RiskLevel.HIGH))
        assertFalse(coordinator.observe(true, true, true, RiskLevel.CRITICAL))
        assertFalse(coordinator.observe(true, true, true, RiskLevel.MEDIUM))
        assertFalse(coordinator.observe(true, true, true, RiskLevel.LOW))
        assertTrue(coordinator.observe(true, true, true, RiskLevel.CRITICAL))
    }

    @Test fun stopRearmsAndHandoffNeedsNoNetworkOrDeliveryClaim() {
        val coordinator = EmergencyResponse()
        assertTrue(coordinator.observe(true, true, true, RiskLevel.HIGH))
        assertFalse(coordinator.observe(false, true, true, RiskLevel.CRITICAL))
        assertTrue(coordinator.observe(true, true, true, RiskLevel.CRITICAL))
        assertEquals(MessageHandoff.Requested, requestMessage {})
        assertEquals(MessageHandoff.Failed, requestMessage { throw SecurityException() })
    }
}
