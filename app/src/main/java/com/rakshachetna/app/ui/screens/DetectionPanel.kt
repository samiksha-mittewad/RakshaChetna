package com.rakshachetna.app.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import com.rakshachetna.app.domain.model.DetectionMethod
import com.rakshachetna.app.domain.model.DetectionOutcome
import com.rakshachetna.app.domain.model.DetectionResult
import com.rakshachetna.app.domain.model.DetectionType
import com.rakshachetna.app.ui.components.PanelTitle
import com.rakshachetna.app.ui.components.SafetyPanel
import com.rakshachetna.app.ui.components.SupportingText
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val MaxManualText = 500

@Composable
internal fun DetectionPanel(
    results: List<DetectionResult>,
    onClassify: (String) -> Unit,
    onClear: () -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    DisposableEffect(Unit) { onDispose(onClear) }
    SafetyPanel {
        PanelTitle("Intelligent detection")
        SupportingText("Prototype signal analysis. Automatic alerts are disabled.")
        val matched = results.count { it.outcome == DetectionOutcome.Detected && it.type != DetectionType.EmergencyText }
        if (!expanded && matched > 0) Text("$matched live signal patterns matched")
        TextButton(onClick = { expanded = !expanded }) {
            Text(if (expanded) "Hide detection results" else "Show detection results")
        }
        if (expanded) {
            results.filterNot { it.type == DetectionType.EmergencyText }.forEach { result ->
                HorizontalDivider()
                DetectionRow(result)
            }
            HorizontalDivider()
            PanelTitle("Offline emergency text test")
            SupportingText("Type an English, Hindi, or Marathi phrase. This test is separate from the live risk index and stays in memory while the screen is open.")
            OutlinedTextField(
                value = input,
                onValueChange = {
                    input = it.take(MaxManualText)
                    onClear()
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Emergency phrase") },
                minLines = 2,
                maxLines = 4
            )
            Button(onClick = { onClassify(input) }, enabled = input.isNotBlank()) {
                Text("Classify text")
            }
            results.firstOrNull { it.type == DetectionType.EmergencyText }?.let { DetectionRow(it) }
        }
    }
}

@Composable
private fun DetectionRow(result: DetectionResult) {
    val status = when (result.outcome) {
        DetectionOutcome.Detected -> "Pattern matched"
        DetectionOutcome.NotDetected -> "No pattern matched"
        DetectionOutcome.Observed -> "Observed"
        DetectionOutcome.Uncertain -> "Uncertain"
        null -> result.availability.label
    }
    Text("${result.type.title} · $status")
    SupportingText("${result.method.label} · ${result.explanation}")
    if (result.method == DetectionMethod.MLModel && result.score != null) {
        SupportingText("Model score ${"%.2f".format(LocalConfiguration.current.locales[0], result.score)}")
    }
    result.timestamp?.let {
        SupportingText("Updated ${it.atZone(ZoneId.systemDefault()).format(detectionTimeFormat)}")
    }
}

private val detectionTimeFormat = DateTimeFormatter.ofPattern("HH:mm:ss")
