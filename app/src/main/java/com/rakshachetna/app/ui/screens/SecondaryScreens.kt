package com.rakshachetna.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.rakshachetna.app.domain.model.Appearance
import com.rakshachetna.app.ui.components.PageHeading
import com.rakshachetna.app.ui.components.PanelTitle
import com.rakshachetna.app.ui.components.SafetyPage
import com.rakshachetna.app.ui.components.SafetyPanel
import com.rakshachetna.app.ui.components.SupportingText

@Composable
internal fun HeatMapScreen() {
    SafetyPage {
        PageHeading("Safety heat map")
        SafetyPanel {
            PanelTitle("Map data unavailable")
            SupportingText("There is no verified location risk data connected to this prototype.")
        }
    }
}

@Composable
internal fun IncidentHistoryScreen(onBack: () -> Unit) {
    SafetyPage {
        BackButton(onBack)
        PageHeading("Incident history")
        SafetyPanel {
            PanelTitle("Incident recording unavailable")
            SupportingText("This prototype does not create or store incident records.")
        }
    }
}

@Composable
internal fun ProfileScreen(
    appearance: Appearance,
    onAppearance: (Appearance) -> Unit,
    onContacts: () -> Unit,
    onHistory: () -> Unit,
    onLogin: () -> Unit,
    monitoring: com.rakshachetna.app.services.MonitoringState,
    onToggle: () -> Unit,
    onMonitor: () -> Unit
) {
    SafetyPage {
        PageHeading("Profile & settings")
        MonitoringPanel(monitoring.status, onToggle, monitoring.message)
        SafetyPanel {
            PanelTitle("Monitoring permissions")
            SupportingText("Location and microphone are optional per session. For signal availability, battery status and permission controls, open Monitor.")
            Text("Experimental risk · ${monitoring.risk.assessment.level.label}")
            TextButton(onClick = onMonitor) { Text("Open Monitor") }
        }
        SafetyPanel {
            PanelTitle("Appearance")
            androidx.compose.foundation.layout.Column(Modifier.selectableGroup()) {
                Appearance.entries.forEach { option ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                            selected = appearance == option,
                            onClick = { onAppearance(option) },
                            role = Role.RadioButton
                        ),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = appearance == option, onClick = null)
                        Text(option.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
        SafetyPanel {
            PanelTitle("Your data")
            SupportingText("Device contacts and account contacts are kept separate.")
            TextButton(onClick = onContacts, modifier = Modifier.heightIn(min = 48.dp)) { Text("Trusted contacts") }
            TextButton(onClick = onHistory, modifier = Modifier.heightIn(min = 48.dp)) { Text("Incident history") }
        }
        SafetyPanel {
            PanelTitle("Account")
            TextButton(onClick = onLogin, modifier = Modifier.heightIn(min = 48.dp)) { Text("Manage account") }
        }
    }
}

@Composable
internal fun BackButton(onBack: () -> Unit) {
    TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) { Text("Back") }
}
