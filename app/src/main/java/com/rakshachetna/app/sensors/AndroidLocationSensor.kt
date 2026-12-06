package com.rakshachetna.app.sensors

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import com.rakshachetna.app.domain.model.Position
import com.rakshachetna.app.domain.model.Reading
import com.rakshachetna.app.domain.model.Sample
import com.rakshachetna.app.domain.model.SensorStatus
import java.time.Instant

internal class AndroidLocationSensor(private val context: Context) : LocationListener {
    private val manager = context.getSystemService(LocationManager::class.java)
    private var provider: String? = null
    private var registeredAt = 0L
    var reading: Reading<Position> = Reading(SensorStatus.Ready)
        private set

    @SuppressLint("MissingPermission") // Both grants are checked before registration.
    fun reconcile(enabled: Boolean) {
        val manager = manager ?: return clear(SensorStatus.Unavailable)
        val gps = LocationManager.GPS_PROVIDER
        val network = LocationManager.NETWORK_PROVIDER
        val providers = manager.allProviders
        if (gps !in providers && network !in providers) return clear(SensorStatus.Unavailable)
        if (!enabled) return clear(SensorStatus.Ready)
        if (!OptionalSensor.Location.granted(context)) return clear(SensorStatus.PermissionRequired)

        try {
            val next = when {
                context.hasPermission(Manifest.permission.ACCESS_FINE_LOCATION) &&
                    gps in providers && manager.isProviderEnabled(gps) -> gps
                network in providers && manager.isProviderEnabled(network) -> network
                else -> null
            }
            if (next == null) return clear(SensorStatus.Disabled)
            if (provider == next) return
            clear(SensorStatus.Waiting)
            registeredAt = SystemClock.elapsedRealtimeNanos()
            manager.requestLocationUpdates(next, 3_000L, 0f, this, Looper.getMainLooper())
            provider = next
        } catch (_: SecurityException) {
            clear(SensorStatus.PermissionRequired)
        } catch (_: RuntimeException) {
            clear(SensorStatus.Error)
        }
    }

    fun stop() = clear(SensorStatus.Ready)

    private fun clear(status: SensorStatus) {
        if (provider != null) runCatching { manager?.removeUpdates(this) }
        provider = null
        reading = Reading(status)
    }

    override fun onLocationChanged(location: Location) {
        if (location.provider != provider || provider == null) return
        if (!OptionalSensor.Location.granted(context) ||
            (provider == LocationManager.GPS_PROVIDER &&
                !context.hasPermission(Manifest.permission.ACCESS_FINE_LOCATION))
        ) {
            clear(SensorStatus.PermissionRequired)
            return
        }
        val timestamp = location.elapsedRealtimeNanos
        if (timestamp < registeredAt || timestamp <= (reading.sample?.elapsedNanos ?: 0) ||
            location.latitude !in -90.0..90.0 || location.longitude !in -180.0..180.0
        ) return
        reading = Reading(SensorStatus.Receiving, Sample(Position(
            latitude = location.latitude,
            longitude = location.longitude,
            accuracyMeters = if (location.hasAccuracy()) location.accuracy.takeIf { it.isFinite() && it >= 0 } else null,
            speedMetersPerSecond = if (location.hasSpeed()) location.speed.takeIf { it.isFinite() && it >= 0 } else null,
            time = location.time.takeIf { it > 0 }?.let(Instant::ofEpochMilli),
            gps = provider == LocationManager.GPS_PROVIDER
        ), timestamp))
    }

    override fun onProviderDisabled(provider: String) {
        if (provider == this.provider) clear(SensorStatus.Disabled)
    }

    override fun onProviderEnabled(provider: String) = Unit

    @Deprecated("Required for older Android versions")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
}
