package com.rakshachetna.app.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import com.rakshachetna.app.domain.model.MotionSensor
import com.rakshachetna.app.domain.model.MotionVector
import com.rakshachetna.app.domain.model.Reading
import com.rakshachetna.app.domain.model.Sample
import com.rakshachetna.app.domain.model.SensorStatus

// Registration and events share the main looper; only the latest vector per source is kept here.
internal class AndroidMotionSensors(context: Context) : SensorEventListener {
    private val manager = context.getSystemService(SensorManager::class.java)
    private val hardware = mapOf(
        MotionSensor.Accelerometer to manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER),
        MotionSensor.Gyroscope to manager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    )
    private val idle = hardware.mapValues { (_, sensor) ->
        Reading<MotionVector>(if (sensor == null) SensorStatus.Unavailable else SensorStatus.Ready)
    }
    private val latest = idle.toMutableMap()
    private val analysisBuffers = MotionSensor.entries.associateWith { ArrayDeque<Sample<MotionVector>>() }

    fun analysisSamples(): Map<MotionSensor, List<Sample<MotionVector>>> =
        analysisBuffers.mapValues { (_, buffer) -> buffer.toList() }
    private var registeredAt = 0L

    fun readings(): Map<MotionSensor, Reading<MotionVector>> = latest.toMap()

    fun start() {
        registeredAt = SystemClock.elapsedRealtimeNanos()
        hardware.forEach { (kind, sensor) ->
            latest[kind] = Reading(when {
                sensor == null -> SensorStatus.Unavailable
                runCatching { manager?.registerListener(this, sensor, 50_000) }.getOrNull() == true ->
                    SensorStatus.Waiting
                else -> SensorStatus.Error
            })
        }
    }

    fun stop() {
        manager?.unregisterListener(this)
        latest.putAll(idle)
        analysisBuffers.values.forEach { it.clear() }
    }

    override fun onSensorChanged(event: SensorEvent) {
        val kind = hardware.entries.firstOrNull { it.value == event.sensor }?.key ?: return
        val current = latest[kind] ?: return
        if ((current.status != SensorStatus.Waiting && current.status != SensorStatus.Receiving) ||
            event.timestamp < registeredAt ||
            event.timestamp <= (current.sample?.elapsedNanos ?: 0) || event.values.size < 3
        ) return
        val (x, y, z) = event.values
        if (x.isFinite() && y.isFinite() && z.isFinite()) {
            val sample = Sample(MotionVector(x, y, z), event.timestamp)
            latest[kind] = Reading(SensorStatus.Receiving, sample)
            val buffer = analysisBuffers.getValue(kind)
            val last = buffer.lastOrNull()
            if (last == null || event.timestamp - last.elapsedNanos >= 20_000_000) {
                buffer.addLast(sample)
                while (buffer.size > 300 || event.timestamp - buffer.first().elapsedNanos > 5_500_000_000) {
                    buffer.removeFirst()
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
}
