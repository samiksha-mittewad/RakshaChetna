package com.rakshachetna.app.services

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.rakshachetna.app.MainActivity
import com.rakshachetna.app.sensors.OptionalSensor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

class SafetyMonitoringService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var session: ForegroundMonitoringSession? = null
    private var microphoneType = false
    private var locationType = false
    private var lastNotice: String? = null
    private var lastVisibilityCheck = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            Stop -> shutdown(null)
            Start -> if (session == null && store.claim(this)) {
                if (!notificationsAllowed(this)) {
                    shutdown("Allow monitoring notifications before starting.")
                    return START_NOT_STICKY
                }
                try {
                    promote()
                    val monitoring = ForegroundMonitoringSession(this, scope, ::publish)
                    session = monitoring
                    active = this
                    monitoring.start()
                } catch (_: RuntimeException) {
                    shutdown("Android could not start safety monitoring. Open the app and try again.")
                }
            }
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun changeSensor(sensor: OptionalSensor, enabled: Boolean) {
        val monitoring = session ?: return
        if (enabled) {
            if (!sensor.granted(this)) return
            val previousMic = microphoneType
            val previousLocation = locationType
            if (sensor == OptionalSensor.Microphone) microphoneType = true
            if (sensor == OptionalSensor.Location) locationType = true
            try {
                promote()
            } catch (_: RuntimeException) {
                microphoneType = previousMic
                locationType = previousLocation
                monitoring.report("Android did not allow ${sensor.title.lowercase()} in this session. Try again while the app is visible.")
                return
            }
        }
        when (sensor) {
            OptionalSensor.Location -> monitoring.setLocation(enabled)
            OptionalSensor.Microphone -> monitoring.setMicrophone(enabled)
            OptionalSensor.Bluetooth -> Unit
        }
    }

    private fun promote() {
        val notification = notification(store.state.value)
        if (Build.VERSION.SDK_INT >= 29) {
            var types = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
            if (locationType) types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            if (microphoneType && Build.VERSION.SDK_INT >= 30) types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            startForeground(NotificationId, notification, types)
        } else startForeground(NotificationId, notification)
    }

    private fun publish(state: MonitoringState) {
        if (session == null) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastVisibilityCheck >= 2_000 || lastVisibilityCheck == 0L) {
            lastVisibilityCheck = now
            if (!notificationVisible(this)) {
                shutdown("Monitoring stopped because its notification was disabled.")
                return
            }
        }
        store.publish(this, state)
        val label = summary(state)
        if (label != lastNotice) {
            try {
                getSystemService(NotificationManager::class.java).notify(NotificationId, notification(state))
                lastNotice = label
            } catch (_: RuntimeException) {
                shutdown("Monitoring stopped because its notification could not be updated.")
            }
        }
    }

    private fun summary(state: MonitoringState): String {
        val microphone = if (state.snapshot.microphoneEnabled) "Mic on" else "Mic off"
        val location = if (state.snapshot.locationEnabled) "Location on" else "Location off"
        return "Risk ${state.risk.assessment.level.label} · $microphone · $location"
    }

    private fun notification(state: MonitoringState): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val stop = PendingIntent.getService(this, 1, Intent(this, SafetyMonitoringService::class.java).setAction(Stop),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        fun base() = Notification.Builder(this, Channel)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Safety monitoring active")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Stop monitoring", stop).build())
        return base().setContentText(summary(state)).setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(base().setContentText("Tap to open RakshaChetna").build()).build()
    }

    private fun shutdown(message: String?) {
        cleanup(message)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun cleanup(message: String?) {
        val current = session
        session = null
        if (active === this) active = null
        current?.stop()
        store.release(this, message)
    }

    override fun onDestroy() {
        cleanup("Android ended the monitoring session.")
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val Channel = "safety_monitoring"
        private const val NotificationId = 71
        private const val Start = "com.rakshachetna.app.monitor.START"
        private const val Stop = "com.rakshachetna.app.monitor.STOP"
        private val store = MonitoringStore()
        private var active: SafetyMonitoringService? = null
        internal val state = store.state

        internal fun notificationsAllowed(context: Context): Boolean {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(Channel, "Safety monitoring", NotificationManager.IMPORTANCE_LOW))
            return notificationVisible(context)
        }

        private fun notificationVisible(context: Context): Boolean {
            val manager = context.getSystemService(NotificationManager::class.java)
            return manager.areNotificationsEnabled() &&
                (manager.getNotificationChannel(Channel)?.importance ?: NotificationManager.IMPORTANCE_NONE) >
                    NotificationManager.IMPORTANCE_NONE
        }

        internal fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, SafetyMonitoringService::class.java).setAction(Start))
            } catch (_: RuntimeException) {
                store.startupFailed("Android blocked monitoring startup. Open the app and try again.")
            }
        }

        internal fun stop(context: Context) {
            val service = active
            if (service != null) service.shutdown(null)
            else context.stopService(Intent(context, SafetyMonitoringService::class.java))
        }

        internal fun change(sensor: OptionalSensor, enabled: Boolean) = active?.changeSensor(sensor, enabled)
        internal fun setManualText(result: com.rakshachetna.app.domain.model.DetectionResult?) {
            active?.session?.setManualText(result)
        }
    }
}
