package com.rakshachetna.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.rakshachetna.app.data.remote.IncidentKind
import com.rakshachetna.app.data.remote.IncidentStatus
import com.rakshachetna.app.services.MonitoringState
import com.rakshachetna.app.ui.IncidentUiState
import com.rakshachetna.app.ui.IncidentViewModel
import com.rakshachetna.app.ui.components.PageHeading
import com.rakshachetna.app.ui.components.PanelTitle
import com.rakshachetna.app.ui.components.SafetyPage
import com.rakshachetna.app.ui.components.SafetyPanel
import com.rakshachetna.app.ui.components.SupportingText
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun IncidentHistoryScreen(
    state: IncidentUiState,
    model: IncidentViewModel,
    monitoring: MonitoringState,
    onBack: () -> Unit,
    onLogin: () -> Unit
) {
    val owner = state.owner
    var showSave by remember(owner) { mutableStateOf(false) }
    val detail = state.detail
    val inDetails = detail.loading || detail.data != null || detail.error != null
    LaunchedEffect(owner, state.configured) {
        if (owner != null && state.configured) model.refreshHistory()
    }
    if (showSave && owner != null) SaveIncidentDialog(
        IncidentKind.Incident, model.canIncludeLocation(monitoring), state,
        onDismiss = { showSave = false },
        onSave = { location -> model.save(IncidentKind.Incident, monitoring, location, owner) { showSave = false } }
    )
    BackHandler(inDetails) { model.closeDetail() }
    SafetyPage {
        BackButton(if (inDetails) model::closeDetail else onBack)
        PageHeading(if (inDetails) "Incident details" else "Incident history")
        if (!showSave) state.message?.let { SupportingText(it) }
        if (!state.configured || owner == null) {
            IncidentAccessPanel(state, onLogin)
        } else if (inDetails) {
            IncidentDetails(state, model)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !state.writing, onClick = {
                    model.clearMessage()
                    showSave = true
                }) { Text("Record incident") }
                TextButton(enabled = !state.history.loading, onClick = { model.refreshHistory() }) { Text("Refresh") }
            }
            OutboxPanel(state, model)
            if (state.history.loading) LinearProgressIndicator()
            if (state.historyUsingCache) SupportingText("Showing last synchronized history. It may be out of date.")
            state.history.error?.let { SupportingText(it) }
            val page = state.history.data
            val visible = page?.items.orEmpty()
            if (page != null && page.items.isEmpty() && state.history.error == null) {
                SafetyPanel { SupportingText("No synced incidents for this account.") }
            }
            visible.forEach { incident ->
                SafetyPanel {
                    PanelTitle(incident.kind.label)
                    SupportingText("Synchronized")
                    SupportingText("${displayDate(incident.occurredAt)} · ${incident.status.name} · Risk ${incident.risk.name}")
                    TextButton(onClick = { model.openDetail(incident.id) }) { Text("View details") }
                }
            }
            if (page?.nextCursor != null) {
                TextButton(enabled = !state.history.loading, onClick = { model.refreshHistory(append = true) }) {
                    Text("Load older incidents")
                }
            }
        }
    }
}

@Composable
private fun OutboxPanel(state: IncidentUiState, model: IncidentViewModel) {
    state.queueError?.let { SupportingText(it) }
    val synchronized = state.history.data?.items.orEmpty().mapTo(mutableSetOf()) { it.id }
    val entries = state.outbox.entries.filterNot { it.issue == null && it.input.id in synchronized }
    if (entries.isEmpty()) return
    var showAll by remember(state.owner) { mutableStateOf(false) }
    val waiting = entries.count { it.issue == null }
    val rejected = entries.size - waiting
    SafetyPanel {
        PanelTitle("Saved on this device")
        SupportingText("$waiting awaiting sync · $rejected need review")
        if (state.outbox.notBeforeMillis > System.currentTimeMillis() && waiting > 0) {
            SupportingText("Sync will retry after a temporary backend or network failure.")
        }
        if (waiting > 0) {
            TextButton(onClick = model::scheduleSync, enabled = !state.writing) { Text("Request sync") }
        }
        (if (showAll) entries else entries.take(5)).forEach { item ->
            Text("${item.input.kind.label} · ${displayDate(item.input.occurredAt)}")
            if (item.issue != null) {
                SupportingText("Sync failed · ${item.issue}")
                TextButton(enabled = !state.writing, onClick = { model.discardRejected(item.input.id) }) {
                    Text("Remove rejected entry")
                }
            } else SupportingText("Awaiting sync")
        }
        if (entries.size > 5) {
            TextButton(onClick = { showAll = !showAll }) { Text(if (showAll) "Show fewer" else "Show all queued records") }
        }
    }
}

@Composable
private fun IncidentDetails(state: IncidentUiState, model: IncidentViewModel) {
    if (state.detail.loading) LinearProgressIndicator()
    state.detail.error?.let { SupportingText(it) }
    val details = state.detail.data ?: return
    val incident = details.incident
    var confirmDelete by remember(incident.id) { mutableStateOf(false) }
    var confirmIntent by remember(incident.id) { mutableStateOf(false) }
    var confirmAudio by remember(state.owner, incident.id) { mutableStateOf<String?>(null) }
    if (confirmDelete) ConfirmIncidentAction(
        "Delete this incident?",
        "This also removes its alert and evidence metadata from your incident history.",
        "Delete",
        { confirmDelete = false },
        { confirmDelete = false; model.delete(incident.id) }
    )
    if (confirmIntent) ConfirmIncidentAction(
        "Record call intent?",
        "This adds a backend record for this incident. Use SOS to open the phone dialer.",
        "Record intent",
        { confirmIntent = false },
        { confirmIntent = false; model.recordCallIntent(incident.id) }
    )
    SafetyPanel {
        PanelTitle(incident.kind.label)
        SupportingText("Occurred ${displayDate(incident.occurredAt)}")
        SupportingText("Synced ${displayDate(incident.receivedAt)}")
        Text("${incident.status.name} · Experimental risk ${incident.risk.name}")
        incident.summary?.let { SupportingText(it) }
        if (incident.latitude != null && incident.longitude != null) {
            SupportingText("Saved location ${incident.latitude}, ${incident.longitude}")
        } else SupportingText("Location unavailable for this record.")
        val resolved = incident.status == IncidentStatus.Resolved
        TextButton(
            enabled = !state.writing && !state.detail.loading,
            onClick = { model.updateStatus(incident.id, if (resolved) IncidentStatus.Open else IncidentStatus.Resolved) }
        ) { Text(if (resolved) "Reopen incident" else "Mark resolved") }
        TextButton(enabled = !state.writing, onClick = { confirmDelete = true }) { Text("Delete incident") }
        details.metadataError?.let {
            SupportingText(it)
            TextButton(onClick = { model.openDetail(incident.id) }) { Text("Reload details") }
        }
    }
    if (incident.kind == IncidentKind.Sos) SafetyPanel {
        PanelTitle("Alert intents")
        SupportingText("The backend records intent only. Delivery status is reported separately.")
        details.alerts?.let { page ->
            if (page.items.isEmpty()) SupportingText("No intents recorded.")
            page.items.forEach {
                val status = if (it.deliveryStatus == "not_sent") "Not sent" else "Delivery unverified"
                Text("${it.channel.name} · $status")
                SupportingText(displayDate(it.recordedAt))
            }
            if (page.nextCursor != null) {
                TextButton(enabled = !state.detail.loading, onClick = { model.moreMetadata(incident.id, alerts = true) }) {
                    Text("Load more alert intents")
                }
            }
        }
        TextButton(enabled = !state.writing, onClick = { confirmIntent = true }) { Text("Record call intent") }
    }
    SafetyPanel {
        PanelTitle("Evidence metadata")
        confirmAudio?.let { recording ->
            ConfirmIncidentAction(
                "Attach selected recording metadata?",
                "This links the file hash, size and timestamp to this SOS. Audio stays private on the device.",
                "Share metadata",
                { confirmAudio = null },
                { confirmAudio = null; model.attachAudioMetadata(incident.id, recording) }
            )
        }
        SupportingText("Synced entries contain metadata only. Local audio can be played below.")
        if (incident.kind == IncidentKind.Sos && state.owner != null) {
            key(state.owner, incident.id) {
                PrivateRecordingList(
                    owner = state.owner, incidentId = incident.id,
                    syncedIds = details.evidence?.items.orEmpty().map { it.id }.toSet(),
                    busy = state.writing, onAttach = { confirmAudio = it }
                )
            }
        }
        details.evidence?.let { page ->
            if (page.items.isEmpty()) SupportingText("No metadata recorded.")
            page.items.forEach {
                Text("${it.mediaType.name} · ${it.sizeBytes} bytes")
                SupportingText(displayDate(it.capturedAt))
                var confirm by remember(it.id) { mutableStateOf(false) }
                if (confirm) ConfirmIncidentAction(
                    "Remove metadata?",
                    "This removes the backend record for this file.",
                    "Remove",
                    { confirm = false },
                    { confirm = false; model.deleteEvidence(incident.id, it.id) }
                )
                TextButton(enabled = !state.writing, onClick = { confirm = true }) { Text("Remove metadata") }
            }
            if (page.nextCursor != null) {
                TextButton(enabled = !state.detail.loading, onClick = { model.moreMetadata(incident.id, alerts = false) }) {
                    Text("Load more metadata")
                }
            }
        }
    }
}

@Composable
internal fun SaveIncidentDialog(
    kind: IncidentKind,
    locationAvailable: Boolean,
    state: IncidentUiState,
    onDismiss: () -> Unit,
    onSave: (Boolean) -> Unit
) {
    var location by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!state.writing) onDismiss() },
        title = { Text(if (kind == IncidentKind.Sos) "Save SOS record" else "Record incident") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SupportingText("Save the time and available experimental risk summary to your private history. Offline records sync when connected.")
                if (kind == IncidentKind.Sos) SupportingText("Saving a record does not place a call or send an alert.")
                Row(
                    Modifier.heightIn(min = 48.dp).toggleable(
                        value = location, enabled = locationAvailable && !state.writing,
                        role = Role.Checkbox, onValueChange = { location = it }
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Checkbox(checked = location, onCheckedChange = null, enabled = locationAvailable && !state.writing)
                    Text("Include current location")
                }
                if (!locationAvailable) SupportingText("A fresh location from Monitor is unavailable.")
                state.message?.let { SupportingText(it) }
            }
        },
        confirmButton = {
            TextButton(enabled = !state.writing, onClick = { onSave(location && locationAvailable) }) {
                Text(if (state.writing) "Saving…" else "Save record")
            }
        },
        dismissButton = { TextButton(enabled = !state.writing, onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ConfirmIncidentAction(
    title: String,
    description: String,
    button: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(description) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(button) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
internal fun IncidentAccessPanel(state: IncidentUiState, onLogin: () -> Unit) {
    SafetyPanel {
        if (!state.configured) {
            PanelTitle("Incident backend unavailable")
            SupportingText("Configure a backend URL for this build to access your incident records.")
        } else {
            PanelTitle("Sign in for private incident records")
            TextButton(onClick = onLogin) { Text("Sign in") }
        }
    }
}

private val IncidentKind.label get() = if (this == IncidentKind.Sos) "SOS record" else "Incident"

private fun displayDate(value: String): String = runCatching {
    OffsetDateTime.parse(value).atZoneSameInstant(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT))
}.getOrDefault("Time unavailable")
