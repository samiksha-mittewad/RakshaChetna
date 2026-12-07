package com.rakshachetna.app.data.local

import com.rakshachetna.app.data.remote.IncidentInput
import com.rakshachetna.app.data.remote.incidentJson
import com.rakshachetna.app.data.remote.incidentUuid
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable

@Serializable
internal data class PendingIncident(val input: IncidentInput, val issue: String? = null)

@Serializable
internal data class IncidentOutbox(
    val entries: List<PendingIncident> = emptyList(),
    val notBeforeMillis: Long = 0,
    val retryCount: Int = 0
)

internal interface IncidentQueueStorage {
    suspend fun read(name: String): String?
    suspend fun write(name: String, value: String?)
}

internal class IncidentQueue(private val storage: IncidentQueueStorage) {
    private val mutex = Mutex()
    private val revision = MutableStateFlow(0L)
    val changes = revision.asStateFlow()

    suspend fun read(owner: String): IncidentOutbox = mutex.withLock { readFile(file(owner)) }

    suspend fun add(owner: String, incident: IncidentInput) = edit(owner) { state ->
        val existing = state.entries.firstOrNull { it.input.id == incident.id }
        if (existing != null) {
            require(existing.input == incident)
            state
        } else {
            check(state.entries.size < 250) { "Incident queue is full" }
            state.copy(entries = state.entries + PendingIncident(incident))
        }
    }

    suspend fun remove(owner: String, id: String, failedOnly: Boolean = false) = edit(owner) { state ->
        state.copy(entries = state.entries.filterNot { it.input.id == id && (!failedOnly || it.issue != null) })
    }

    suspend fun reject(owner: String, id: String, message: String) = edit(owner) { state ->
        state.copy(entries = state.entries.map { if (it.input.id == id) it.copy(issue = message) else it })
    }

    suspend fun backOff(owner: String, until: Long) = edit(owner) { state ->
        state.copy(notBeforeMillis = maxOf(state.notBeforeMillis, until), retryCount = (state.retryCount + 1).coerceAtMost(10))
    }

    suspend fun resetBackoff(owner: String) = edit(owner) { it.copy(notBeforeMillis = 0, retryCount = 0) }

    private fun file(owner: String) = "incident_outbox_${incidentUuid(owner)}"

    private suspend fun readFile(name: String): IncidentOutbox =
        storage.read(name)?.let { incidentJson.decodeFromString<IncidentOutbox>(it) } ?: IncidentOutbox()

    private suspend fun edit(owner: String, change: (IncidentOutbox) -> IncidentOutbox) = mutex.withLock {
        val name = file(owner)
        val previous = readFile(name)
        val next = change(previous)
        if (previous != next) {
            storage.write(name, if (next == IncidentOutbox()) null else incidentJson.encodeToString(next))
            revision.update { it + 1 }
        }
    }
}
