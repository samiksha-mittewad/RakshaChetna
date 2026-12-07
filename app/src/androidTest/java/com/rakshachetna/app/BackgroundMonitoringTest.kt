package com.rakshachetna.app

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rakshachetna.app.domain.model.RiskLevel
import com.rakshachetna.app.services.MonitoringStatus
import com.rakshachetna.app.services.SafetyMonitoringService
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackgroundMonitoringTest {
    @Test fun leavingActivityKeepsSessionAndNotificationStopClearsIt() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        if (Build.VERSION.SDK_INT >= 33) {
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
        val activity = instrumentation.startActivitySync(Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        instrumentation.waitForIdleSync()
        val store = SafetyMonitoringService.state
        val manager = context.getSystemService(NotificationManager::class.java)
        try {
            instrumentation.runOnMainSync { SafetyMonitoringService.start(context) }
            await { store.value.snapshot.capturedAt != null }
            instrumentation.runOnMainSync { activity.moveTaskToBack(true) }
            val before = store.value.snapshot.elapsedNanos
            await { store.value.snapshot.elapsedNanos > before }
            assertEquals(MonitoringStatus.Listening, store.value.status)
            fun stopAction() = manager.activeNotifications.asSequence()
                .flatMap { it.notification.actions.orEmpty().asSequence() }
                .firstOrNull { it.title.toString() == "Stop monitoring" }
            await { stopAction() != null }
            requireNotNull(stopAction()).actionIntent.send()
            await { store.value.status == MonitoringStatus.Off && manager.activeNotifications.isEmpty() }
            assertNull(store.value.snapshot.capturedAt)
            assertEquals(RiskLevel.UNASSESSED, store.value.risk.assessment.level)
            assertTrue(store.value.risk.history.isEmpty())
        } finally {
            instrumentation.runOnMainSync {
                SafetyMonitoringService.stop(context)
                activity.finish()
            }
        }
    }

    private fun await(predicate: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + 10_000
        while (!predicate() && SystemClock.elapsedRealtime() < end) SystemClock.sleep(50)
        assertTrue("Monitoring state did not settle before timeout", predicate())
    }
}
