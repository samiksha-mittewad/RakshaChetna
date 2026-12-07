package com.rakshachetna.app.domain.model

internal enum class MotionSensor(val label: String) {
    Accelerometer("Accelerometer"),
    Gyroscope("Gyroscope")
}

internal enum class SensorStatus(val label: String) {
    Unavailable("Unavailable"),
    Ready("Available"),
    Waiting("Waiting for readings"),
    Receiving("Receiving data"),
    PermissionRequired("Permission required"),
    Disabled("Disabled"),
    Stale("Stale"),
    Error("Sensor error")
}

internal enum class Appearance(val label: String) {
    System("System default"), Light("Light"), Dark("Dark")
}

@kotlinx.serialization.Serializable
internal data class TrustedContact(val id: String, val name: String, val phone: String)
