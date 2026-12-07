package com.rakshachetna.app.data.remote

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import kotlinx.serialization.SerializationException
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

internal class IncidentFailure(
    val code: Int? = null,
    val retryAfterMillis: Long? = null,
    val temporary: Boolean = code in setOf(408, 429) || (code != null && code in 500..599),
    val messageForUser: String = when (code) {
        400 -> "The history page expired. Refresh history to start again."
        401 -> "Sign in again to reconnect incident history."
        404 -> "This record is unavailable. Refresh history."
        409 -> "The server reported a record conflict. Review the entry."
        410 -> "This record was previously deleted."
        413, 422 -> "The backend rejected this record. Review the entry."
        429 -> "Incident sync is rate limited. Try again later."
        else -> if (temporary) "Incident backend is temporarily unavailable." else "The incident request could not be completed."
    }
) : Exception(messageForUser)

internal fun retryAfterMillis(value: String?, now: Instant = Instant.now()): Long? {
    val header = value?.trim() ?: return null
    header.toLongOrNull()?.let { return it.coerceIn(0L, Long.MAX_VALUE / 1_000) * 1_000 }
    return runCatching {
        val until = ZonedDateTime.parse(header, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant()
        Duration.between(now, until).toMillis().coerceAtLeast(0)
    }.getOrNull()
}

internal fun interface IncidentTokens {
    suspend fun token(owner: String, rejectedToken: String?): String
}

private fun createIncidentTransport(base: String): HttpClient = HttpClient(OkHttp) {
    followRedirects = false
    engine {
        config {
            followRedirects(false)
            followSslRedirects(false)
            retryOnConnectionFailure(false)
        }
    }
    // Render can hold the first request while the free instance starts.
    val render = base.startsWith("https://") && java.net.URI(base).host?.endsWith(".onrender.com") == true
    install(HttpTimeout) {
        connectTimeoutMillis = 5_000
        socketTimeoutMillis = if (render) 65_000 else 10_000
        requestTimeoutMillis = if (render) 70_000 else 15_000
    }
}

internal class IncidentApi(
    private val base: String,
    private val tokens: IncidentTokens,
    private val transport: HttpClient = createIncidentTransport(base)
) {
    val configured get() = base.isNotBlank()

    suspend fun create(owner: String, input: IncidentInput): Incident =
        fetch(owner, "/incidents", HttpMethod.Post, incidentJson.encodeToString(input), setOf(200, 201))

    suspend fun list(owner: String, cursor: String?): IncidentPage<Incident> =
        fetch(owner, page("/incidents", cursor))

    suspend fun get(owner: String, id: String): Incident = fetch(owner, path(id))

    suspend fun update(owner: String, id: String, status: IncidentStatus): Incident =
        fetch(owner, path(id), HttpMethod.Patch, incidentJson.encodeToString(IncidentUpdate(status)))

    suspend fun delete(owner: String, id: String) {
        authorized(owner, HttpMethod.Delete, path(id), null, setOf(204))
    }

    suspend fun report(owner: String, days: Int = 30): IncidentReport =
        fetch(owner, "/incidents/report?days=${days.also { require(it in 1..90) }}")

    suspend fun heatMap(owner: String, days: Int = 30): IncidentHeatMap =
        fetch(owner, "/incidents/heat-map?days=${days.also { require(it in 1..90) }}")

    suspend fun alerts(owner: String, id: String, cursor: String? = null): IncidentPage<AlertIntent> =
        fetch(owner, page(path(id) + "/alerts", cursor))

    suspend fun recordAlert(owner: String, id: String, input: AlertInput): AlertIntent =
        fetch(owner, path(id) + "/alerts", HttpMethod.Post, incidentJson.encodeToString(input), setOf(200, 201))

    suspend fun evidence(owner: String, id: String, cursor: String? = null): IncidentPage<EvidenceMetadata> =
        fetch(owner, page(path(id) + "/evidence", cursor))

    suspend fun recordEvidence(owner: String, id: String, input: EvidenceInput): EvidenceMetadata =
        fetch(owner, path(id) + "/evidence", HttpMethod.Post, incidentJson.encodeToString(input), setOf(200, 201))

    suspend fun deleteEvidence(owner: String, id: String, evidenceId: String) {
        authorized(owner, HttpMethod.Delete, path(id) + "/evidence/" + incidentUuid(evidenceId), null, setOf(204))
    }

    private fun path(id: String) = "/incidents/" + incidentUuid(id)
    private fun page(path: String, cursor: String?) =
        if (cursor == null) path else "$path?cursor=${incidentUuid(cursor)}"

    private suspend inline fun <reified T> fetch(
        owner: String,
        path: String,
        method: HttpMethod = HttpMethod.Get,
        body: String? = null,
        accepted: Set<Int> = setOf(200)
    ): T = decode(authorized(owner, method, path, body, accepted))

    private inline fun <reified T> decode(value: String): T = try {
        incidentJson.decodeFromString(value)
    } catch (_: SerializationException) {
        throw IncidentFailure(temporary = true, messageForUser = "The backend returned an unreadable response.")
    } catch (_: IllegalArgumentException) {
        throw IncidentFailure(temporary = true, messageForUser = "The backend returned an invalid response.")
    }

    private suspend fun authorized(
        owner: String, method: HttpMethod, path: String, body: String?, accepted: Set<Int>
    ): String {
        if (!configured) throw IncidentFailure(messageForUser = "Incident backend is not configured.")
        val first = tokens.token(owner, null)
        suspend fun verifiedRequest(token: String): String {
            val identity = decode<BackendIdentity>(wire(HttpMethod.Get, "/auth/me", token, null, setOf(200)))
            if (!identity.userId.equals(incidentUuid(owner).toString(), ignoreCase = true)) {
                throw IncidentFailure(messageForUser = "Backend identity does not match this account.")
            }
            // Authorization used for the write must be the very token verified above.
            if (tokens.token(owner, null) != token) throw IncidentFailure(temporary = true)
            return wire(method, path, token, body, accepted)
        }
        return try {
            verifiedRequest(first)
        } catch (failure: IncidentFailure) {
            if (failure.code != 401) throw failure
            verifiedRequest(tokens.token(owner, first))
        }
    }

    private suspend fun wire(
        method: HttpMethod, path: String, token: String, body: String?, accepted: Set<Int>
    ): String = try {
        val response = transport.request(base + path) {
            this.method = method
            bearerAuth(token)
            if (body != null) {
                contentType(ContentType.Application.Json)
                setBody(body)
            }
        }
        if (response.status.value !in accepted) {
            response.bodyAsText()
            throw IncidentFailure(response.status.value, retryAfterMillis(response.headers[HttpHeaders.RetryAfter]))
        }
        if (response.status.value == 204) "" else response.bodyAsText()
    } catch (_: HttpRequestTimeoutException) {
        throw IncidentFailure(temporary = true)
    } catch (_: IOException) {
        throw IncidentFailure(temporary = true)
    }
}
