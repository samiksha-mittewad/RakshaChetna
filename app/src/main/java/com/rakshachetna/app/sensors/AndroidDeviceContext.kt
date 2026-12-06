package com.rakshachetna.app.sensors

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import com.rakshachetna.app.domain.model.DeviceContext
import com.rakshachetna.app.domain.model.Reading
import com.rakshachetna.app.domain.model.Sample
import com.rakshachetna.app.domain.model.SensorStatus
import java.time.ZonedDateTime

internal class AndroidDeviceContext(private val context: Context) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val bluetooth = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val wifi = mutableSetOf<Network>()
    private var wifiListener: ConnectivityManager.NetworkCallback? = null

    fun start() {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (wifiListener === this) wifi.add(network)
            }

            override fun onLost(network: Network) {
                if (wifiListener === this) wifi.remove(network)
            }
        }
        try {
            connectivity?.registerNetworkCallback(
                NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(),
                callback,
                Handler(Looper.getMainLooper())
            ) ?: return
            wifiListener = callback
        } catch (_: RuntimeException) {
            wifiListener = null
        }
    }

    fun stop() {
        wifiListener?.let { runCatching { connectivity?.unregisterNetworkCallback(it) } }
        wifiListener = null
        wifi.clear()
    }

    fun sample(now: Long): Sample<DeviceContext> {
        val internet = runCatching {
            connectivity?.let { manager ->
                val active = manager.activeNetwork ?: return@let false
                manager.getNetworkCapabilities(active)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            }
        }.getOrNull()
        val battery = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val percent = if (level != null && scale != null && scale > 0 && level in 0..scale) {
            (100L * level / scale).toInt()
        } else null
        val charging = when (battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)) {
            BatteryManager.BATTERY_STATUS_CHARGING -> true
            BatteryManager.BATTERY_STATUS_DISCHARGING, BatteryManager.BATTERY_STATUS_NOT_CHARGING,
            BatteryManager.BATTERY_STATUS_FULL -> false
            else -> null
        }
        return Sample(DeviceContext(
            internet, wifiListener?.let { wifi.isNotEmpty() }, readBluetooth(now),
            percent, charging, ZonedDateTime.now()
        ), now)
    }

    @SuppressLint("MissingPermission") // Checked dynamically for Android 12 and newer.
    private fun readBluetooth(now: Long): Reading<Boolean> {
        val adapter = bluetooth ?: return Reading(SensorStatus.Unavailable)
        if (!OptionalSensor.Bluetooth.granted(context)) return Reading(SensorStatus.PermissionRequired)
        return try {
            Reading(SensorStatus.Receiving, Sample(adapter.isEnabled, now))
        } catch (_: SecurityException) {
            Reading(SensorStatus.PermissionRequired)
        } catch (_: RuntimeException) {
            Reading(SensorStatus.Error)
        }
    }
}
