package com.rakshachetna.app.ui.screens

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.rakshachetna.app.sensors.hasPermission
import com.rakshachetna.app.services.SafetyMonitoringService
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.rakshachetna.app.domain.model.MotionSensor
import com.rakshachetna.app.domain.model.SensorStatus
import com.rakshachetna.app.domain.model.RiskSessionState
import com.rakshachetna.app.ui.components.RiskAssessmentPanel
import com.rakshachetna.app.services.MonitoringStatus
import com.rakshachetna.app.ui.components.BrandMark
import com.rakshachetna.app.ui.components.PageHeading
import com.rakshachetna.app.ui.components.PanelTitle
import com.rakshachetna.app.ui.components.SafetyIcon
import com.rakshachetna.app.ui.components.SafetyPage
import com.rakshachetna.app.ui.components.SafetyPanel
import com.rakshachetna.app.ui.components.ScreenSpacing
import com.rakshachetna.app.ui.components.SupportingText
import com.rakshachetna.app.ui.components.Symbol
import com.rakshachetna.app.ui.theme.EmergencyRed

@Composable
internal fun DashboardScreen(
    status: MonitoringStatus,
    notice: String?,
    sensors: Map<MotionSensor, SensorStatus>,
    risk: RiskSessionState,
    contactCount: Int,
    contactsOnDevice: Boolean,
    onToggle: () -> Unit,
    onSos: () -> Unit,
    onContacts: () -> Unit,
    onHistory: () -> Unit
) {
    SafetyPage {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            BrandMark()
            Text("RakshaChetna", style = MaterialTheme.typography.titleMedium)
        }
        PageHeading("Safety dashboard")
        MonitoringPanel(status, onToggle, notice)
        Button(
            onClick = onSos,
            modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp),
            shape = MaterialTheme.shapes.medium,
            colors = ButtonDefaults.buttonColors(containerColor = EmergencyRed, contentColor = Color.White)
        ) {
            Text("SOS · Emergency options", style = MaterialTheme.typography.titleMedium)
        }
        RiskAssessmentPanel(risk)
        SensorPanel(sensors)
        SafetyPanel {
            PanelTitle("Trusted contacts")
            SupportingText(
                if (!contactsOnDevice) "Manage contacts for your signed-in account."
                else if (contactCount == 1) "1 contact saved on this device."
                else "$contactCount contacts saved on this device."
            )
            TextButton(onClick = onContacts, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Manage contacts")
            }
        }
        SafetyPanel {
            PanelTitle("Recent incidents")
            SupportingText("Review your private records and any incidents waiting to sync.")
            TextButton(onClick = onHistory, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Open incident history")
            }
        }
    }
}

@Composable
internal fun MonitoringPanel(status: MonitoringStatus, onToggle: () -> Unit, notice: String? = null) {
    val context = LocalContext.current
    var notificationBlocked by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notificationBlocked = !granted
        if (granted) onToggle()
    }
    val running = status == MonitoringStatus.Listening
    val accent by animateColorAsState(
        if (running) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "Monitoring status"
    )
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
    ) {
        Column(
            Modifier.padding(ScreenSpacing.page),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Sensor monitoring", style = MaterialTheme.typography.titleMedium)
                SafetyIcon(Symbol.Pulse, MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(accent, CircleShape))
                Text(
                    if (running) "Listening" else "Stopped",
                    style = MaterialTheme.typography.headlineSmall
                )
            }
            Text(
                "Background monitoring uses a persistent notification. Android or battery restrictions can interrupt it.",
                style = MaterialTheme.typography.bodyMedium
            )
            if (running) SupportingText("Background session active. Stop here or in the notification.")
            notice?.let { SupportingText(it) }
            if (notificationBlocked) {
                SupportingText("Allow monitoring notifications so you can see and stop the session.")
                TextButton(onClick = {
                    context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                }) { Text("Notification settings") }
            }
            OutlinedButton(
                onClick = {
                    when {
                        running -> onToggle()
                        Build.VERSION.SDK_INT >= 33 && !context.hasPermission(Manifest.permission.POST_NOTIFICATIONS) ->
                            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        SafetyMonitoringService.notificationsAllowed(context) -> {
                            notificationBlocked = false
                            onToggle()
                        }
                        else -> notificationBlocked = true
                    }
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(if (running) "Stop monitoring" else "Start monitoring")
            }
        }
    }
}

@Composable
private fun SensorPanel(sensors: Map<MotionSensor, SensorStatus>) {
    SafetyPanel {
        PanelTitle("Motion sensors")
        sensors.forEach { (sensor, status) ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(sensor.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                SupportingText(status.label)
            }
        }
    }
}
