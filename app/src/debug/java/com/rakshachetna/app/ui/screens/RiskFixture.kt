package com.rakshachetna.app.ui.screens

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import com.rakshachetna.app.domain.model.RiskLevel
import com.rakshachetna.app.ui.components.SafetyPanel

@Composable
internal fun RiskFixture(seconds: Int) {
    var level by remember { mutableStateOf<RiskLevel?>(null) }
    var outcome by remember { mutableStateOf<String?>(null) }
    SafetyPanel {
        Text("Debug risk fixture · local only")
        for (risk in listOf(RiskLevel.HIGH, RiskLevel.CRITICAL)) {
            TextButton(onClick = { outcome = null; level = risk }) { Text("Test ${risk.label} countdown") }
        }
        outcome?.let { Text(it) }
    }
    level?.let { risk ->
        SafetyCheckDialog(risk, seconds,
            onCancel = { level = null; outcome = "${risk.label} fixture cancelled." },
            onConfirm = { level = null; outcome = "${risk.label} fixture confirmed." })
    }
}
