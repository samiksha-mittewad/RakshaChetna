package com.rakshachetna.app.sensors

import android.annotation.SuppressLint
import android.bluetooth.*
import android.content.Context
import android.os.Build
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import java.util.UUID

internal fun heartRateBpm(packet: ByteArray): Int? {
    if (packet.size < 2) return null
    val flags = packet[0].toInt() and 255
    if (flags and 6 == 4) return null
    val low = packet[1].toInt() and 255
    val value = if (flags and 1 == 0) low else {
        if (packet.size < 3) return null
        low or ((packet[2].toInt() and 255) shl 8)
    }
    return value.takeIf { it > 0 }
}

internal sealed interface HeartRateEvent {
    data class Sample(val bpm: Int?) : HeartRateEvent
    data class Status(val text: String) : HeartRateEvent
}

private fun adoptedUuid(value: String) = UUID.fromString("0000$value-0000-1000-8000-00805f9b34fb")
private val heartRateService = adoptedUuid("180d")
private val heartRateMeasurement = adoptedUuid("2a37")
private val clientConfiguration = adoptedUuid("2902")

@SuppressLint("MissingPermission")
@Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
internal fun observeWearableHeartRate(context: Context, device: BluetoothDevice) = callbackFlow {
    fun stop(reason: String) {
        trySend(HeartRateEvent.Status(reason))
        close()
    }
    val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            try {
                if (status != BluetoothGatt.GATT_SUCCESS || newState == BluetoothProfile.STATE_DISCONNECTED) {
                    stop("Wearable disconnected.")
                } else if (newState == BluetoothProfile.STATE_CONNECTED && !gatt.discoverServices()) {
                    stop("Could not discover wearable services.")
                }
            } catch (_: SecurityException) { stop("Bluetooth permission unavailable.") }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                stop("Wearable service discovery failed.")
                return
            }
            val measurement = gatt.getService(heartRateService)?.getCharacteristic(heartRateMeasurement)
            val descriptor = measurement?.getDescriptor(clientConfiguration)
            if (measurement == null || descriptor == null) {
                stop("This device does not expose standard heart-rate notifications.")
                return
            }
            try {
                val started = gatt.setCharacteristicNotification(measurement, true) &&
                    if (Build.VERSION.SDK_INT >= 33) {
                        gatt.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) ==
                            BluetoothStatusCodes.SUCCESS
                    } else {
                        descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        gatt.writeDescriptor(descriptor)
                    }
                if (!started) stop("Could not subscribe to heart rate.")
            } catch (_: SecurityException) { stop("Bluetooth permission unavailable.") }
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            if (descriptor.uuid != clientConfiguration) return
            if (status == BluetoothGatt.GATT_SUCCESS) trySend(HeartRateEvent.Status("Waiting for heart rate…"))
            else stop("Wearable rejected the subscription.")
        }

        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            if (characteristic.uuid == heartRateMeasurement) trySend(HeartRateEvent.Sample(heartRateBpm(value)))
        }

        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            characteristic.value?.let { onCharacteristicChanged(gatt, characteristic, it) }
        }
    }
    val gatt = try {
        device.connectGatt(context.applicationContext, false, callback, BluetoothDevice.TRANSPORT_LE)
    } catch (_: SecurityException) { null }
    if (gatt == null) stop("Could not connect. Check Bluetooth and Nearby devices permission.")
    awaitClose { try { gatt?.close() } catch (_: SecurityException) { } }
}
