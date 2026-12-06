package com.rakshachetna.app.ui.screens

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.rakshachetna.app.emergency.openPhoneDialer

@Composable
internal fun EmergencyDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var dialerUnavailable by rememberSaveable { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Emergency options") },
        text = {
            Text(
                if (dialerUnavailable) {
                    "The phone dialer is unavailable on this device. Use another phone to call local emergency services."
                } else {
                    "RakshaChetna has not sent any alerts. You can open your phone dialer to call local emergency services yourself."
                }
            )
        },
        confirmButton = {
            TextButton(onClick = {
                if (openPhoneDialer(context)) onDismiss() else dialerUnavailable = true
            }) { Text("Open phone dialer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
