package com.rakshachetna.app.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.util.UUID

internal val incidentJson = Json { ignoreUnknownKeys = true }

internal fun incidentUuid(value: String): UUID = UUID.fromString(value).also {
    require(it.toString().equals(value, ignoreCase = true))
}

@Serializable
internal enum class IncidentKind { @SerialName("incident") Incident, @SerialName("sos") Sos }

@Serializable
internal enum class IncidentRisk {
    @SerialName("unknown") Unknown, @SerialName("low") Low, @SerialName("medium") Medium,
    @SerialName("high") High, @SerialName("critical") Critical
}

@Serializable
internal enum class IncidentStatus { @SerialName("open") Open, @SerialName("resolved") Resolved }

@Serializable
internal data class IncidentInput(
    val id: String,
    val kind: IncidentKind,
    @SerialName("occurred_at") val occurredAt: String,
    @SerialName("risk_level") val risk: IncidentRisk,
    val latitude: Double? = null,
    val longitude: Double? = null,
    @SerialName("detection_summary") val summary: String? = null
) {
    init {
        incidentUuid(id)
        require(Instant.parse(occurredAt) >= Instant.parse("2000-01-01T00:00:00Z"))
        require((latitude == null) == (longitude == null))
        require(latitude == null || latitude in -90.0..90.0)
        require(longitude == null || longitude in -180.0..180.0)
        require(summary == null || summary.trim().length in 1..500)
    }
}

@Serializable
internal data class Incident(
    val id: String,
    val kind: IncidentKind,
    @SerialName("occurred_at") val occurredAt: String,
    @SerialName("received_at") val receivedAt: String,
    @SerialName("risk_level") val risk: IncidentRisk,
    val latitude: Double?,
    val longitude: Double?,
    @SerialName("detection_summary") val summary: String?,
    val status: IncidentStatus
)

@Serializable
internal data class IncidentUpdate(val status: IncidentStatus)

@Serializable
internal data class IncidentPage<T>(val items: List<T>, @SerialName("next_cursor") val nextCursor: String?)

@Serializable
internal data class BackendIdentity(@SerialName("user_id") val userId: String)

@Serializable
internal data class IncidentReport(
    val days: Int, val total: Int,
    @SerialName("by_kind") val byKind: Map<String, Int>,
    @SerialName("by_risk") val byRisk: Map<String, Int>
)

@Serializable
internal data class HeatCell(
    @SerialName("latitude_floor") val latitudeFloor: Double,
    @SerialName("longitude_floor") val longitudeFloor: Double,
    val count: Int
)

@Serializable
internal data class IncidentHeatMap(
    val days: Int,
    @SerialName("cell_degrees") val cellDegrees: Double,
    @SerialName("minimum_count") val minimumCount: Int,
    val cells: List<HeatCell>,
    val truncated: Boolean
)

@Serializable
internal enum class AlertChannel { @SerialName("sms") Sms, @SerialName("call") Call, @SerialName("push") Push }

@Serializable
internal data class AlertInput(val id: String, val channel: AlertChannel)

@Serializable
internal data class AlertIntent(
    val id: String,
    @SerialName("incident_id") val incidentId: String,
    val channel: AlertChannel,
    @SerialName("delivery_status") val deliveryStatus: String,
    @SerialName("recorded_at") val recordedAt: String
)

@Serializable
internal enum class EvidenceType {
    @SerialName("audio/wav") Wav, @SerialName("audio/mp4") AudioMp4, @SerialName("image/jpeg") Jpeg,
    @SerialName("image/png") Png, @SerialName("video/mp4") VideoMp4
}

@Serializable
internal data class EvidenceInput(
    val id: String,
    @SerialName("media_type") val mediaType: EvidenceType,
    @SerialName("size_bytes") val sizeBytes: Long,
    val sha256: String,
    @SerialName("captured_at") val capturedAt: String
)

@Serializable
internal data class EvidenceMetadata(
    val id: String,
    @SerialName("incident_id") val incidentId: String,
    @SerialName("media_type") val mediaType: EvidenceType,
    @SerialName("size_bytes") val sizeBytes: Long,
    val sha256: String,
    @SerialName("captured_at") val capturedAt: String
)
