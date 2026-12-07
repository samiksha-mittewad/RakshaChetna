package com.rakshachetna.app.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.rakshachetna.app.sensors.HeartRateEvent
import com.rakshachetna.app.sensors.hasPermission
import com.rakshachetna.app.sensors.observeWearableHeartRate
import com.rakshachetna.app.ui.components.*
import kotlinx.coroutines.delay

@SuppressLint("MissingPermission")
@Composable
internal fun WearableScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var devices by remember { mutableStateOf<List<Pair<BluetoothDevice, String>>>(emptyList()) }
    var selected by remember { mutableStateOf<BluetoothDevice?>(null) }
    var status by remember { mutableStateOf("Pair a compatible device in Android Bluetooth settings first.") }
    var reading by remember { mutableStateOf<Int?>(null) }
    var sequence by remember { mutableIntStateOf(0) }

    fun loadPaired() {
        devices = try {
            context.getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices.orEmpty()
                .map { it to (it.name ?: "Unnamed paired device") }.sortedBy { it.second }
        } catch (_: SecurityException) { emptyList() }
        status = if (devices.isEmpty()) "No paired device available. Check Bluetooth and pairing." else "Select your heart-rate device."
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) loadPaired() else status = "Nearby devices permission denied."
    }
    LaunchedEffect(selected, lifecycle) {
        val device = selected ?: return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                status = "Connecting…"
                observeWearableHeartRate(context, device).collect {
                    when (it) {
                        is HeartRateEvent.Sample -> { reading = it.bpm; sequence++; status = "Connected" }
                        is HeartRateEvent.Status -> { reading = null; status = it.text }
                    }
                }
            } finally { reading = null; selected = null }
        }
    }
    LaunchedEffect(sequence) {
        if (reading != null) {
            delay(10_000)
            reading = null
            status = "Waiting for a fresh reading…"
        }
    }
    SafetyPage {
        BackButton(onBack)
        PageHeading("Paired wearable")
        SafetyPanel {
            SupportingText("Live heart rate from a paired Bluetooth LE device that exposes the standard Heart Rate Service. Readings stay on this screen and do not change the risk score.")
            Text(status)
            reading?.let { Text("$it beats per minute") }
            if (selected == null) {
                TextButton(onClick = {
                    if (Build.VERSION.SDK_INT >= 31 && !context.hasPermission(Manifest.permission.BLUETOOTH_CONNECT)) {
                        permission.launch(Manifest.permission.BLUETOOTH_CONNECT)
                    } else loadPaired()
                }) { Text("Load paired devices") }
                devices.forEach { (device, name) ->
                    TextButton(onClick = { selected = device }) { Text("Connect to $name") }
                }
            } else {
                TextButton(onClick = { reading = null; selected = null; status = "Disconnected." }) { Text("Disconnect") }
            }
        }
    }
}
