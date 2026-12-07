package com.rakshachetna.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.rakshachetna.app.domain.model.TrustedContact
import com.rakshachetna.app.domain.model.isValidContact
import com.rakshachetna.app.ui.components.PageHeading
import com.rakshachetna.app.ui.components.PanelTitle
import com.rakshachetna.app.ui.components.SafetyPage
import com.rakshachetna.app.ui.components.SafetyPanel
import com.rakshachetna.app.ui.components.SupportingText

@Composable
internal fun ContactsScreen(
    contacts: List<TrustedContact>,
    onSave: (String?, String, String) -> Unit,
    onRemove: (String) -> Unit,
    onBack: () -> Unit,
    cloud: Boolean = false,
    busy: Boolean = false,
    message: String? = null,
    cached: Boolean = false,
    onReload: () -> Unit = {}
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var removalId by rememberSaveable { mutableStateOf<String?>(null) }

    SafetyPage {
        BackButton(onBack)
        PageHeading("Trusted contacts", if (cloud) "Contacts for this account. Device contacts stay separate."
            else "Device contacts. These are kept separate from signed-in accounts.")
        if (cloud) {
            TextButton(onClick = onReload, enabled = !busy) { Text("Reload account contacts") }
            if (busy) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
            if (cached) SupportingText("Showing last synchronized contacts. They may be out of date.")
            message?.let { SupportingText(it) }
        }
        Button(
            enabled = !busy,
            onClick = { editingId = null; editing = true },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) { Text("Add contact") }
        if (contacts.isEmpty() && !busy && message == null) {
            SafetyPanel { PanelTitle("No contacts saved") }
        }
        contacts.forEach { contact ->
            SafetyPanel {
                PanelTitle(contact.name)
                SupportingText(contact.phone)
                TextButton(
                    enabled = !busy,
                    onClick = { editingId = contact.id; editing = true },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Edit contact") }
                TextButton(
                    enabled = !busy,
                    onClick = { removalId = contact.id },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Remove contact") }
            }
        }
    }

    if (editing) {
        val existing = contacts.firstOrNull { it.id == editingId }
        ContactEditor(
            existing = existing,
            onSave = { name, phone ->
                onSave(existing?.id, name, phone)
                editing = false
            },
            onDismiss = { editing = false }
        )
    }
    contacts.firstOrNull { it.id == removalId }?.let { contact ->
        AlertDialog(
            onDismissRequest = { removalId = null },
            title = { Text("Remove contact?") },
            text = { Text("Remove ${contact.name} from your contacts?") },
            confirmButton = {
                TextButton(onClick = {
                    onRemove(contact.id)
                    removalId = null
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { removalId = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun ContactEditor(
    existing: TrustedContact?,
    onSave: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by rememberSaveable { mutableStateOf(existing?.name.orEmpty()) }
    var phone by rememberSaveable { mutableStateOf(existing?.phone.orEmpty()) }
    val valid = isValidContact(name, phone)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add contact" else "Edit contact") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("Name") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    singleLine = true,
                    label = { Text("Phone number") },
                    supportingText = { Text("Enter 7 to 15 digits.") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name, phone) }, enabled = valid) { Text("Save contact") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
