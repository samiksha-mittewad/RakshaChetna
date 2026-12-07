package com.rakshachetna.app.ui.screens

import android.Manifest
import android.app.Activity
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import com.rakshachetna.app.domain.model.DetectionResult
import com.rakshachetna.app.domain.model.MotionSensor
import com.rakshachetna.app.domain.model.MotionVector
import com.rakshachetna.app.domain.model.Reading
import com.rakshachetna.app.domain.model.Sample
import com.rakshachetna.app.domain.model.SensorSnapshot
import com.rakshachetna.app.domain.model.RiskSessionState
import com.rakshachetna.app.ui.components.RiskAssessmentPanel
import com.rakshachetna.app.domain.model.SensorStatus
import com.rakshachetna.app.sensors.OptionalSensor
import com.rakshachetna.app.sensors.hasPermission
import com.rakshachetna.app.services.MonitoringStatus
import com.rakshachetna.app.ui.components.PageHeading
import com.rakshachetna.app.ui.components.PanelTitle
import com.rakshachetna.app.ui.components.SafetyPage
import com.rakshachetna.app.ui.components.SafetyPanel
import com.rakshachetna.app.ui.components.SupportingText
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun MonitoringScreen(
    status: MonitoringStatus,
    snapshot: SensorSnapshot,
    notice: String?,
    onToggle: () -> Unit,
    onLocation: (Boolean) -> Unit,
    onMicrophone: (Boolean) -> Unit,
    detections: List<DetectionResult>,
    risk: RiskSessionState,
    timeline: List<com.rakshachetna.app.domain.model.DiagnosticEvent>,
    onClassifyText: (String) -> Unit,
    onClearText: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) {
        generateSequence(context) { (it as? ContextWrapper)?.baseContext }
            .filterIsInstance<Activity>().firstOrNull()
    }
    val running = status == MonitoringStatus.Listening
    var consent by rememberSaveable { mutableStateOf<OptionalSensor?>(null) }
    var pending by rememberSaveable { mutableStateOf<OptionalSensor?>(null) }
    var settings by rememberSaveable { mutableStateOf<OptionalSensor?>(null) }
    var denied by rememberSaveable { mutableStateOf<OptionalSensor?>(null) }

    fun enable(sensor: OptionalSensor) {
        when (sensor) {
            OptionalSensor.Location -> onLocation(true)
            OptionalSensor.Microphone -> onMicrophone(true)
            OptionalSensor.Bluetooth -> Unit
        }
    }

    fun needsRationale(sensor: OptionalSensor) = activity != null && sensor.permissions.any {
        ActivityCompat.shouldShowRequestPermissionRationale(activity, it)
    }

    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val sensor = pending
        pending = null
        if (sensor != null) {
            if (sensor.granted(context)) {
                denied = null
                enable(sensor)
            } else {
                denied = sensor
                if (activity != null && !needsRationale(sensor)) settings = sensor
            }
        }
    }

    SafetyPage {
        PageHeading("Live monitoring", "Sensor readings stay on this device and clear when monitoring stops.")
        MonitoringPanel(status, onToggle, notice)
        RiskAssessmentPanel(risk)
        DetectionPanel(detections, onClassifyText, onClearText)
        DeveloperDiagnostics(snapshot, detections, risk.assessment, timeline)
        snapshot.capturedAt?.let { SupportingText("Snapshot updated ${localTime(it)}") }
        snapshot.motion.forEach { (sensor, reading) ->
            val units = if (sensor == MotionSensor.Accelerometer) "m/s²" else "rad/s"
            SafetyPanel {
                PanelTitle(sensor.label)
                ReadingStatus(reading, snapshot)
                reading.sample?.value?.let { vector ->
                    Text("X ${number(vector.x)}   Y ${number(vector.y)}   Z ${number(vector.z)} $units")
                    SupportingText("Magnitude ${number(vector.magnitude)} $units")
                }
                val history = snapshot.history[sensor].orEmpty()
                if (history.size >= 2) {
                    MotionGraph(history, snapshot.elapsedNanos, sensor.label)
                    SupportingText("Magnitude over the last 10 seconds")
                }
            }
        }
        SafetyPanel {
            PanelTitle("Location")
            val locationPermission = when {
                context.hasPermission(Manifest.permission.ACCESS_FINE_LOCATION) -> "Precise"
                OptionalSensor.Location.granted(context) -> "Approximate"
                else -> "Not granted"
            }
            SupportingText("Permission · $locationPermission")
            ReadingStatus(snapshot.location, snapshot)
            snapshot.location.sample?.value?.let { position ->
                Text(if (position.gps) "GPS fix" else "Network location")
                Text("${number(position.latitude, 5)}, ${number(position.longitude, 5)}")
                SupportingText("Accuracy ${position.accuracyMeters?.let { "±${number(it)} m" } ?: "Unavailable"}")
                SupportingText("Speed ${position.speedMetersPerSecond?.let { "${number(it)} m/s" } ?: "Unavailable"}")
                SupportingText("Fix time ${position.time?.let(::localTime) ?: "Unavailable"}")
            }
            OptionalControl(running && snapshot.location.status != SensorStatus.Unavailable, snapshot.locationEnabled,
                OptionalSensor.Location.title, { consent = OptionalSensor.Location }, { onLocation(false) })
        }
        SafetyPanel {
            PanelTitle("Microphone")
            SupportingText("Permission · ${permissionLabel(context, OptionalSensor.Microphone)}")
            ReadingStatus(snapshot.microphone, snapshot)
            snapshot.microphone.sample?.value?.let { feature ->
                Text("RMS ${number(feature.rms * 100)}%   Peak ${number(feature.peak * 100)}%")
                SupportingText("Zero-crossing rate ${number(feature.zeroCrossingRate * 100)}%")
            }
            OptionalControl(running && snapshot.microphone.status != SensorStatus.Unavailable, snapshot.microphoneEnabled,
                OptionalSensor.Microphone.title, { consent = OptionalSensor.Microphone }, { onMicrophone(false) })
        }
        SafetyPanel {
            PanelTitle("Device context")
            val deviceSample = snapshot.device
            if (deviceSample == null) SupportingText("Start monitoring to read device context.")
            else {
                val device = deviceSample.value
                SupportingText("Last checked ${sampleTime(deviceSample, snapshot)}")
                Text("Internet · ${device.internetValidated.label("Validated", "Not validated")}")
                Text("Wi-Fi · ${device.wifiConnected.label("Connected", "Disconnected")}")
                val bluetooth = device.bluetooth
                Text("Bluetooth · ${bluetooth.sample?.value?.label("On", "Off") ?: bluetooth.status.label}")
                if (bluetooth.status == SensorStatus.PermissionRequired) {
                    OutlinedButton(onClick = { consent = OptionalSensor.Bluetooth }) { Text("Allow Bluetooth status") }
                }
                if ((device.batteryPercent ?: 100) <= 15 && device.charging == false) {
                    SupportingText("Low battery. Android may limit monitoring. Charge the phone or stop to conserve power.")
                }
                Text("Battery · ${device.batteryPercent?.let { "$it%" } ?: "Unavailable"}")
                Text("Charging · ${device.charging.label("Yes", "No")}")
                val period = if (device.daytime) "Day" else "Night"
                Text("Local time · ${device.localTime.format(timeFormat)} · $period")
            }
        }
        denied?.let { SupportingText("${it.title} permission was denied. Other sensors remain available.") }
    }
    consent?.let { sensor ->
        AlertDialog(
            onDismissRequest = { consent = null },
            title = {
                Text(if (needsRationale(sensor)) "${sensor.title} permission required"
                else "Enable ${sensor.title.lowercase(Locale.ROOT)}?")
            },
            text = { Text(sensor.explanation) },
            confirmButton = {
                TextButton(onClick = {
                    consent = null
                    if (running) {
                        if (sensor.granted(context)) enable(sensor) else {
                            pending = sensor
                            request.launch(sensor.permissions)
                        }
                    }
                }) { Text("Continue") }
            },
            dismissButton = { TextButton(onClick = { consent = null }) { Text("Cancel") } }
        )
    }
    settings?.let { sensor ->
        AlertDialog(
            onDismissRequest = { settings = null },
            title = { Text("${sensor.title} permission") },
            text = { Text("Android settings can grant this permission. Start a new monitoring session after returning.") },
            confirmButton = {
                TextButton(onClick = {
                    settings = null
                    context.startActivity(Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null)
                    ))
                }) { Text("Open settings") }
            },
            dismissButton = { TextButton(onClick = { settings = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun OptionalControl(
    available: Boolean, active: Boolean, name: String, onEnable: () -> Unit, onDisable: () -> Unit
) {
    OutlinedButton(enabled = available, onClick = if (active) onDisable else onEnable) {
        Text(if (active) "Turn off ${name.lowercase(Locale.ROOT)}" else "Enable ${name.lowercase(Locale.ROOT)}")
    }
}

@Composable
private fun ReadingStatus(reading: Reading<*>, snapshot: SensorSnapshot) {
    val last = reading.sample?.let { sampleTime(it, snapshot) }
    SupportingText(if (last == null) reading.status.label else "${reading.status.label} · Last update $last")
}

@Composable
private fun MotionGraph(history: List<Sample<MotionVector>>, now: Long, label: String) {
    val color = MaterialTheme.colorScheme.primary
    val baseline = MaterialTheme.colorScheme.outlineVariant
    val upper = (history.maxOf { it.value.magnitude } * 1.1).coerceAtLeast(0.1)
    Canvas(Modifier.fillMaxWidth().height(58.dp).semantics {
        contentDescription = "$label magnitude chart for the last 10 seconds"
    }) {
        fun point(sample: Sample<MotionVector>) = Offset(
            x = size.width * (1f - (now - sample.elapsedNanos) / 10_000_000_000f).coerceIn(0f, 1f),
            y = size.height * (1f - (sample.value.magnitude / upper).toFloat())
        )
        drawLine(baseline, Offset(0f, size.height), Offset(size.width, size.height))
        for (index in 1 until history.size) {
            val previous = history[index - 1]
            val current = history[index]
            if (current.elapsedNanos - previous.elapsedNanos <= 750_000_000) {
                drawLine(color, point(previous), point(current), strokeWidth = 2.dp.toPx())
            }
        }
    }
}

private val timeFormat = DateTimeFormatter.ofPattern("HH:mm:ss")
private fun localTime(time: Instant) = time.atZone(ZoneId.systemDefault()).format(timeFormat)
private fun sampleTime(sample: Sample<*>, snapshot: SensorSnapshot): String {
    val age = sample.ageMillis(snapshot.elapsedNanos) ?: return "Unavailable"
    val time = snapshot.capturedAt ?: return "Unavailable"
    return localTime(time.minusMillis(age))
}
private fun number(value: Number, digits: Int = 2) = "%.${digits}f".format(Locale.getDefault(), value.toDouble())
private fun Boolean?.label(yes: String, no: String) = when (this) {
    true -> yes
    false -> no
    null -> "Unavailable"
}
private fun permissionLabel(context: android.content.Context, sensor: OptionalSensor) =
    if (sensor.granted(context)) "Granted" else "Not granted"
