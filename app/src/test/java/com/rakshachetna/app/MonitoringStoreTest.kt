package com.rakshachetna.app

import com.rakshachetna.app.domain.model.RiskLevel
import com.rakshachetna.app.domain.model.RiskPoint
import com.rakshachetna.app.domain.model.RiskSessionState
import com.rakshachetna.app.domain.model.SensorSnapshot
import com.rakshachetna.app.safetybrain.idleAssessment
import com.rakshachetna.app.services.MonitoringState
import com.rakshachetna.app.services.MonitoringStatus
import com.rakshachetna.app.services.MonitoringStore
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class MonitoringStoreTest {
    @Test fun singleOwnerPublishesAcrossObservers() {
        val store = MonitoringStore()
        val first = Any()
        val duplicate = Any()
        assertTrue(store.claim(first))
        assertFalse(store.claim(duplicate))
        val assessment = idleAssessment().copy(level = RiskLevel.HIGH, index = 65)
        val live = MonitoringState(
            status = MonitoringStatus.Listening, snapshot = SensorSnapshot(microphoneEnabled = true),
            risk = RiskSessionState(assessment, listOf(RiskPoint(Instant.EPOCH, RiskLevel.HIGH, 65)))
        )
        store.publish(first, live)
        store.release(duplicate)
        assertEquals(live, store.state.value)
        store.release(first)
        assertEquals(MonitoringStatus.Off, store.state.value.status)
        assertEquals(RiskLevel.UNASSESSED, store.state.value.risk.assessment.level)
        assertTrue(store.state.value.risk.history.isEmpty())
        assertFalse(store.state.value.snapshot.microphoneEnabled)
    }

    @Test fun terminationRejectsLateUpdatesAndNewProcessStartsIdle() {
        val store = MonitoringStore()
        val old = Any()
        val replacement = Any()
        assertTrue(store.claim(old))
        store.release(old, "Notification disabled")
        assertEquals("Notification disabled", store.state.value.message)
        assertTrue(store.claim(replacement))
        store.publish(old, MonitoringState(status = MonitoringStatus.Listening))
        assertEquals(MonitoringStatus.Off, store.state.value.status)
        assertEquals(MonitoringState(), MonitoringStore().state.value)
    }
}
