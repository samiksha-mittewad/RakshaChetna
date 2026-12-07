package com.rakshachetna.app.ui.screens

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import com.rakshachetna.app.domain.model.*
import com.rakshachetna.app.ui.components.PanelTitle
import com.rakshachetna.app.ui.components.SafetyPanel
import com.rakshachetna.app.ui.components.SupportingText
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
internal fun DeveloperDiagnostics(
    snapshot: SensorSnapshot,
    results: List<DetectionResult>,
    risk: RiskAssessment,
    timeline: List<DiagnosticEvent>
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val locale = LocalConfiguration.current.locales[0]
    fun number(value: Double?) = value?.let { "%.2f".format(locale, it) } ?: "Unavailable"
    val format = DateTimeFormatter.ofPattern("HH:mm:ss.SSS", locale).withZone(ZoneId.systemDefault())
    SafetyPanel {
        PanelTitle("Developer diagnostics")
        TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Hide diagnostics" else "Show diagnostics") }
        if (expanded) {
            val motion = (results.firstOrNull { it.type == DetectionType.Activity }?.detail as? DetectionDetail.Activity)
            fun magnitude(sensor: MotionSensor) = snapshot.motion[sensor]
                ?.takeIf { it.status == SensorStatus.Receiving }?.sample?.value?.magnitude
            Text("Acceleration ${number(magnitude(MotionSensor.Accelerometer))} m/s²")
            Text("Peak acceleration ${number(motion?.peakAcceleration)} m/s²")
            Text("Angular velocity ${number(magnitude(MotionSensor.Gyroscope))} rad/s")
            SupportingText("Activity · ${motion?.pattern?.name ?: "Unavailable"}")
            results.filter { it.source != SignalSource.ManualText }.forEach {
                val time = it.timestamp?.let(format::format) ?: "—"
                SupportingText("${it.type.title} · ${it.availability.label} · ${it.outcome?.name ?: "—"} · score ${number(it.score)} · $time")
                val top = (it.detail as? DetectionDetail.Acoustic)?.top.orEmpty()
                top.forEach { label -> SupportingText("${label.label} · ${number(label.score)}") }
            }
            PanelTitle("Fusion decision")
            SupportingText("${risk.level.label} · ${risk.explanation}")
            risk.contributingSignals.forEach { SupportingText("${number(it.points)} points · ${it.explanation}") }
            risk.contextualAdjustments.forEach { SupportingText("${number(it.points)} points · ${it.explanation}") }
            risk.evidenceNotes.forEach { SupportingText(it) }
            PanelTitle("Recent session events")
            if (timeline.isEmpty()) SupportingText("Start monitoring to collect session events.")
            timeline.takeLast(15).asReversed().forEach { SupportingText("${format.format(it.at)} · ${it.summary}") }
        }
    }
}
