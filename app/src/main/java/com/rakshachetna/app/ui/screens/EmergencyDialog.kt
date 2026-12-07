package com.rakshachetna.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.rakshachetna.app.domain.model.Position
import com.rakshachetna.app.domain.model.RiskLevel
import com.rakshachetna.app.domain.model.TrustedContact
import com.rakshachetna.app.emergency.MessageHandoff
import com.rakshachetna.app.emergency.openPhoneDialer
import com.rakshachetna.app.emergency.requestMessage
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.Instant

internal fun checkInSecondsRemaining(deadlineMillis: Long, nowMillis: Long): Int =
    ((deadlineMillis - nowMillis + 999) / 1000).toInt().coerceAtLeast(0)

@Composable
internal fun SafetyCheckDialog(level: RiskLevel, seconds: Int, onCancel: () -> Unit, onConfirm: () -> Unit) {
    var remaining by remember { mutableIntStateOf(seconds) }
    LaunchedEffect(Unit) {
        val deadline = SystemClock.elapsedRealtime() + seconds * 1000L
        do {
            remaining = checkInSecondsRemaining(deadline, SystemClock.elapsedRealtime())
            if (remaining > 0) delay(200)
        } while (remaining > 0)
    }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Are you safe?") },
        text = { Text("${level.label} experimental risk. Check your surroundings. " +
            if (remaining > 0) "Check-in countdown: $remaining seconds." else "Check-in time ended. No action was sent.") },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Review SOS options") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("I’m safe") } }
    )
}

@Composable
internal fun EmergencyDialog(
    onDismiss: () -> Unit,
    onSaveSos: (() -> Unit)? = null,
    contacts: List<TrustedContact> = emptyList(),
    contactsCached: Boolean = false,
    location: () -> Position? = { null },
    audioAvailable: Boolean = false,
    audioOwner: String? = null
) {
    val context = LocalContext.current
    var selected by remember(contacts) { mutableStateOf<TrustedContact?>(null) }
    var share by remember(selected) { mutableStateOf(false) }
    var status by remember(contacts) { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Emergency options") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Experimental safety prototype. You control calls and messages.")
                TextButton(onClick = {
                    if (openPhoneDialer(context)) onDismiss()
                    else status = "Phone dialer unavailable. Use another phone if needed."
                }) { Text("Open phone dialer") }
                if (onSaveSos != null) TextButton(onClick = onSaveSos) { Text("Save SOS record") }
                if (contactsCached) Text("Showing last synchronized contacts. Verify the recipient before sending.")
                if (contacts.isEmpty()) Text("No trusted contacts available on this device for this session.")
                contacts.forEach { contact ->
                    TextButton(onClick = { selected = contact; status = "Message prepared for review." }) {
                        Text("Prepare SMS to ${contact.name}")
                    }
                }
                selected?.let { contact ->
                    TextButton(onClick = { share = !share }) {
                        Text(if (share) "Location included · Remove" else "Include current location")
                    }
                    TextButton(onClick = {
                        val now = Instant.now()
                        val position = if (share) location() else null
                        if (share && position == null) {
                            status = "Fresh location unavailable. Remove location to continue."
                        } else {
                            val body = buildString {
                                append("Please check on me. SOS requested at $now.")
                                if (position != null) {
                                    val point = "${position.latitude},${position.longitude}"
                                    append("\nLocation: $point\nhttps://www.google.com/maps?q=$point")
                                    position.time?.let {
                                        append("\nFix: $it (about ${Duration.between(it, now).seconds.coerceAtLeast(0)} seconds old)")
                                    } ?: append("\nRecent fix (within 30 seconds); fix timestamp unavailable.")
                                }
                            }
                            status = when (requestMessage {
                                context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", contact.phone, null))
                                    .putExtra("sms_body", body))
                            }) {
                                MessageHandoff.Requested -> "SMS composer requested. Sending and delivery are unverified."
                                MessageHandoff.Unavailable -> "No SMS composer available."
                                MessageHandoff.Failed -> "The SMS composer could not be opened."
                            }
                        }
                    }) { Text("Review in SMS composer") }
                }
                status?.let { Text(it) }
                if (audioAvailable) key(audioOwner) { EmergencyAudio(audioOwner) }
                else Text("Stop safety monitoring before recording emergency audio.")
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
