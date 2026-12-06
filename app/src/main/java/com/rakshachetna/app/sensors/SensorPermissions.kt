package com.rakshachetna.app.sensors

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

internal fun Context.hasPermission(permission: String): Boolean =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

internal enum class OptionalSensor(val title: String, val explanation: String) {
    Location("Location", "Show coordinates and fix accuracy during this session. Approximate permission uses network location when available."),
    Microphone("Microphone", "Measure sound level and short-window features during this session. Audio is processed in memory and is never saved or sent."),
    Bluetooth("Bluetooth", "Read whether this phone’s Bluetooth adapter is on. The app does not scan for devices.");

    val permissions: Array<String> get() = when (this) {
        Location -> arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        Microphone -> arrayOf(Manifest.permission.RECORD_AUDIO)
        Bluetooth -> if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_CONNECT)
            else emptyArray()
    }

    fun granted(context: Context) = permissions.isEmpty() || permissions.any(context::hasPermission)
}
