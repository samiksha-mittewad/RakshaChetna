package com.rakshachetna.app.ui

import android.Manifest
import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rakshachetna.app.data.local.IncidentOutbox
import com.rakshachetna.app.data.remote.AlertChannel
import com.rakshachetna.app.data.remote.AlertInput
import com.rakshachetna.app.data.remote.AlertIntent
import com.rakshachetna.app.data.remote.EvidenceMetadata
import com.rakshachetna.app.data.remote.Incident
import com.rakshachetna.app.data.remote.IncidentFailure
import com.rakshachetna.app.data.remote.IncidentHeatMap
import com.rakshachetna.app.data.remote.IncidentInput
import com.rakshachetna.app.data.remote.IncidentKind
import com.rakshachetna.app.data.remote.IncidentPage
import com.rakshachetna.app.data.remote.IncidentReport
import com.rakshachetna.app.data.remote.IncidentRisk
import com.rakshachetna.app.data.remote.IncidentStatus
import com.rakshachetna.app.data.repository.IncidentRepository
import com.rakshachetna.app.domain.model.RiskInput
import com.rakshachetna.app.domain.model.RiskLevel
import com.rakshachetna.app.domain.model.SensorStatus
import com.rakshachetna.app.sensors.hasPermission
import com.rakshachetna.app.services.MonitoringState
import com.rakshachetna.app.services.MonitoringStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import com.rakshachetna.app.data.remote.EvidenceInput
import com.rakshachetna.app.data.remote.EvidenceType
import com.rakshachetna.app.ui.screens.emergencyAudioFolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.rakshachetna.app.data.local.AccountCache
import com.rakshachetna.app.data.remote.SupabaseBackend
import java.time.Duration
import java.time.Instant
import java.util.UUID

internal data class IncidentLoad<T>(val data: T? = null, val loading: Boolean = false, val error: String? = null)

internal data class IncidentAnalytics(val report: IncidentReport, val heatMap: IncidentHeatMap)

internal data class IncidentDetail(
    val incident: Incident,
    val alerts: IncidentPage<AlertIntent>? = null,
    val evidence: IncidentPage<EvidenceMetadata>? = null,
    val metadataError: String? = null
)

internal data class IncidentUiState(
    val configured: Boolean,
    val owner: String? = null,
    val outbox: IncidentOutbox = IncidentOutbox(),
    val queueError: String? = null,
    val history: IncidentLoad<IncidentPage<Incident>> = IncidentLoad(),
    val historyCachedAt: Long? = null,
    val historyUsingCache: Boolean = false,
    val analytics: IncidentLoad<IncidentAnalytics> = IncidentLoad(),
    val detail: IncidentLoad<IncidentDetail> = IncidentLoad(),
    val writing: Boolean = false,
    val message: String? = null
)

internal class IncidentViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = IncidentRepository.get(application)
    private val api = repository.api
    private val storage = SupabaseBackend.get(application).storage
    private val historyCache = AccountCache("history", IncidentPage.serializer(Incident.serializer()),
        { storage.read(it) }, { name, value -> storage.write(name, value) })
    private val ui = MutableStateFlow(IncidentUiState(api.configured))
    val state = ui.asStateFlow()

    private var accountBinding: Job? = null
    private var accountJob: Job? = null
    private var selectedId: String? = null
    private var alertDraft: Pair<String, AlertInput>? = null
    private var detailJob: Job? = null

    fun bind(account: StateFlow<AccountState>) {
        if (accountBinding != null) return
        accountBinding = viewModelScope.launch {
            account.map { it.contactOwner }.distinctUntilChanged().collect(::changeOwner)
        }
    }

    private fun changeOwner(owner: String?) {
        accountJob?.cancel()
        selectedId = null
        alertDraft = null
        detailJob = null
        ui.value = IncidentUiState(api.configured, owner)
        if (owner == null) return
        val job = SupervisorJob(viewModelScope.coroutineContext[Job])
        accountJob = job
        CoroutineScope(viewModelScope.coroutineContext + job).launch {
            var first = true
            repository.queue.changes.collect {
                try {
                    val previous = ui.value.outbox
                    val current = repository.queue.read(owner)
                    ui.update { it.copy(outbox = current, queueError = null) }
                    if (first && current.entries.any { it.issue == null }) repository.schedule(owner)
                    if (previous.entries.any { old ->
                            old.issue == null && current.entries.none { it.input.id == old.input.id }
                        } && ui.value.history.data != null
                    ) {
                        refreshHistory()
                    }
                } catch (failure: Exception) {
                    if (failure is CancellationException) throw failure
                    ui.update { it.copy(queueError = "The private incident queue could not be read.") }
                }
                first = false
            }
        }
    }

    fun save(
        kind: IncidentKind,
        monitoring: MonitoringState,
        includeLocation: Boolean,
        expectedOwner: String,
        onSaved: () -> Unit
    ) = write(expectedOwner) { owner ->
        val location = if (includeLocation) currentLocation(monitoring) else null
        if (includeLocation && location == null) {
            throw IncidentFailure(messageForUser = "A fresh, permitted location is unavailable. Save without location or try again.")
        }
        val now = Instant.now()
        val assessment = monitoring.risk.assessment.takeIf {
            val time = it.timestamp
            monitoring.status == MonitoringStatus.Listening && time != null && time <= now &&
                Duration.between(time, now).seconds <= 15
        }
        val risk = when (assessment?.level) {
            RiskLevel.LOW -> IncidentRisk.Low
            RiskLevel.MEDIUM -> IncidentRisk.Medium
            RiskLevel.HIGH -> IncidentRisk.High
            RiskLevel.CRITICAL -> IncidentRisk.Critical
            else -> IncidentRisk.Unknown
        }
        val summary = assessment?.index?.let { index ->
            val labels = assessment.contributingSignals.map {
                if (it.input == RiskInput.EmergencyText) "On-device phrase detection" else it.input.label
            }.distinct()
            "Experimental risk index: $index/100" + if (labels.isEmpty()) "." else ". Signals: ${labels.joinToString()}."
        }
        val input = IncidentInput(
            UUID.randomUUID().toString(), kind, now.toString(), risk,
            location?.latitude, location?.longitude, summary
        )
        repository.queue.add(owner, input)
        onSaved()
        try {
            repository.schedule(owner, append = true)
            "Incident saved on this device. Sync is pending."
        } catch (_: IllegalStateException) {
            "Incident saved on this device. Reopen history to retry scheduling sync."
        }
    }

    fun currentLocation(monitoring: MonitoringState) = monitoring.snapshot.location
        .takeIf {
            val context = getApplication<Application>()
            monitoring.status == MonitoringStatus.Listening && monitoring.snapshot.locationEnabled &&
                it.status == SensorStatus.Receiving &&
                (context.hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ||
                    context.hasPermission(Manifest.permission.ACCESS_FINE_LOCATION))
        }?.sample?.takeIf { sample -> sample.ageMillis(SystemClock.elapsedRealtimeNanos()) in 0L..30_000L }
        ?.value?.takeIf { it.latitude in -90.0..90.0 && it.longitude in -180.0..180.0 }

    fun canIncludeLocation(monitoring: MonitoringState): Boolean = currentLocation(monitoring) != null

    fun markHistoryStale() {
        ui.update { it.copy(historyUsingCache = it.history.data != null) }
    }

    fun refreshHistory(append: Boolean = false) {
        val before = ui.value.history
        if (before.loading) return
        val cursor = if (append) before.data?.nextCursor ?: return else null
        launchForOwner { owner ->
            ui.update { it.copy(history = before.copy(loading = true, error = null)) }
            try {
                if (before.data == null) {
                    val cached = try {
                        historyCache.load(owner)
                    } catch (failure: Exception) {
                        if (failure is CancellationException) throw failure
                        null
                    }
                    if (cached != null) ui.update {
                        it.copy(history = IncidentLoad(cached.data, loading = true),
                            historyCachedAt = cached.savedAt, historyUsingCache = true)
                    }
                }
                val page = api.list(owner, cursor)
                val combined = if (append) page.copy(items = (before.data!!.items + page.items).distinctBy { it.id }) else page
                val saved = persistHistory(owner, combined)
                ui.update { it.copy(history = IncidentLoad(combined), historyCachedAt = saved, historyUsingCache = false) }
            } catch (failure: Exception) {
                val error = failure.describe("Incident history could not be loaded.")
                ui.update { it.copy(history = it.history.copy(loading = false, error = error),
                    historyUsingCache = it.history.data != null) }
            }
        }
    }

    private suspend fun persistHistory(owner: String, page: IncidentPage<Incident>?): Long? {
        if (page == null) return null
        return try {
            historyCache.save(owner, page.copy(items = page.items.take(500)))
            System.currentTimeMillis()
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            null
        }
    }

    fun refreshAnalytics(days: Int = 30) {
        val before = ui.value.analytics
        if (before.loading) return
        launchForOwner { owner ->
            ui.update { it.copy(analytics = before.copy(loading = true, error = null)) }
            try {
                val analytics = coroutineScope {
                    val report = async { api.report(owner, days) }
                    val map = async { api.heatMap(owner, days) }
                    IncidentAnalytics(report.await(), map.await())
                }
                ui.update { it.copy(analytics = IncidentLoad(analytics)) }
            } catch (failure: Exception) {
                val error = failure.describe("Personal reports could not be loaded.")
                ui.update { it.copy(analytics = before.copy(loading = false, error = error)) }
            }
        }
    }

    fun closeDetail() {
        selectedId = null
        alertDraft = null
        detailJob?.cancel()
        ui.update { it.copy(detail = IncidentLoad()) }
    }

    fun openDetail(id: String) {
        val before = ui.value.detail.data?.takeIf { it.incident.id == id }
            ?: ui.value.history.data?.items?.firstOrNull { it.id == id }?.let { IncidentDetail(it) }
        detailJob?.cancel()
        selectedId = id
        detailJob = launchForOwner { owner ->
            ui.update { it.copy(detail = IncidentLoad(before, loading = true)) }
            try {
                val incident = api.get(owner, id)
                val detail = try {
                    coroutineScope {
                        val alerts = async { if (incident.kind == IncidentKind.Sos) api.alerts(owner, id) else null }
                        val evidence = async { api.evidence(owner, id) }
                        IncidentDetail(incident, alerts.await(), evidence.await())
                    }
                } catch (failure: Exception) {
                    IncidentDetail(incident, metadataError = failure.describe("Alert and evidence records could not be loaded."))
                }
                ui.update { it.copy(detail = IncidentLoad(detail)) }
            } catch (failure: Exception) {
                val error = failure.describe("Incident details could not be loaded.")
                ui.update { it.copy(detail = IncidentLoad(before, error = error)) }
            }
        }
    }

    fun moreMetadata(id: String, alerts: Boolean) {
        val before = ui.value.detail.data?.takeIf { it.incident.id == id }
            ?: ui.value.history.data?.items?.firstOrNull { it.id == id }?.let { IncidentDetail(it) } ?: return
        val cursor = (if (alerts) before.alerts?.nextCursor else before.evidence?.nextCursor) ?: return
        detailJob?.cancel()
        detailJob = launchForOwner { owner ->
            ui.update { it.copy(detail = IncidentLoad(before, loading = true)) }
            try {
                val detail = if (alerts) {
                    val page = api.alerts(owner, id, cursor)
                    before.copy(alerts = page.copy(items = (before.alerts!!.items + page.items).distinctBy { it.id }))
                } else {
                    val page = api.evidence(owner, id, cursor)
                    before.copy(evidence = page.copy(items = (before.evidence!!.items + page.items).distinctBy { it.id }))
                }
                ui.update { it.copy(detail = IncidentLoad(detail.copy(metadataError = null))) }
            } catch (failure: Exception) {
                val error = failure.describe("More records could not be loaded.")
                ui.update { it.copy(detail = IncidentLoad(before.copy(metadataError = error))) }
            }
        }
    }

    fun updateStatus(id: String, status: IncidentStatus) = write { owner ->
        val incident = api.update(owner, id, status)
        ui.update { state ->
            state.copy(history = state.history.copy(data = state.history.data?.let { page ->
                page.copy(items = page.items.map { if (it.id == id) incident else it })
            }))
        }
        persistHistory(owner, ui.value.history.data)
        if (selectedId == id) openDetail(id)
        "Incident status updated."
    }

    fun delete(id: String) = write { owner ->
        api.delete(owner, id)
        ui.update { state ->
            state.copy(
                history = state.history.copy(data = state.history.data?.let { page ->
                    page.copy(items = page.items.filterNot { it.id == id })
                }),
                analytics = IncidentLoad()
            )
        }
        persistHistory(owner, ui.value.history.data)
        if (selectedId == id) closeDetail()
        refreshHistory()
        "Incident deleted."
    }

    fun recordCallIntent(id: String) = write { owner ->
        val input = alertDraft?.takeIf { it.first == id }?.second
            ?: AlertInput(UUID.randomUUID().toString(), AlertChannel.Call).also { alertDraft = id to it }
        api.recordAlert(owner, id, input)
        alertDraft = null
        if (selectedId == id) openDetail(id)
        "Call intent recorded. Delivery status: not sent."
    }

    fun attachAudioMetadata(incidentId: String, recordingId: String) = write { owner ->
        val input = withContext(Dispatchers.IO) {
            val folder = emergencyAudioFolder(getApplication<Application>(), owner)
            val canonicalId = UUID.fromString(recordingId).toString()
            require(canonicalId == recordingId)
            val file = java.io.File(folder, "$canonicalId.m4a")
            if (!file.isFile || file.length() <= 0) {
                throw IncidentFailure(messageForUser = "The selected recording is no longer available for this account.")
            }
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { stream ->
                val buffer = ByteArray(8192)
                while (true) {
                    val size = stream.read(buffer)
                    if (size < 0) break
                    digest.update(buffer, 0, size)
                }
            }
            EvidenceInput(
                com.rakshachetna.app.ui.screens.evidenceRecordingId(incidentId, recordingId),
                EvidenceType.AudioMp4, file.length(), digest.digest().joinToString("") { "%02x".format(it) },
                Instant.ofEpochMilli(file.lastModified()).toString()
            )
        }
        api.recordEvidence(owner, incidentId, input)
        if (selectedId == incidentId) openDetail(incidentId)
        "Audio metadata saved. The recording remains on this device."
    }

    fun deleteEvidence(incidentId: String, evidenceId: String) = write { owner ->
        api.deleteEvidence(owner, incidentId, evidenceId)
        if (selectedId == incidentId) openDetail(incidentId)
        "Evidence metadata entry removed."
    }

    fun discardRejected(id: String) = write { owner ->
        repository.queue.remove(owner, id, failedOnly = true)
        "Rejected local entry removed."
    }

    fun scheduleSync() = write { owner ->
        repository.schedule(owner, append = true)
        "Sync requested. It runs when connected and the retry window allows."
    }

    fun clearMessage() = ui.update { it.copy(message = null) }

    private fun write(expectedOwner: String? = ui.value.owner, action: suspend (String) -> String) {
        if (ui.value.writing || expectedOwner != ui.value.owner) return
        launchForOwner { owner ->
            ui.update { it.copy(writing = true, message = null) }
            try {
                val message = action(owner)
                ui.update { it.copy(writing = false, message = message) }
            } catch (failure: Exception) {
                val error = failure.describe("The incident action could not be completed.")
                ui.update { it.copy(writing = false, message = error) }
            }
        }
    }

    private fun launchForOwner(action: suspend (String) -> Unit): Job? {
        val owner = ui.value.owner ?: return null
        val job = accountJob ?: return null
        if (!api.configured) return null
        return CoroutineScope(viewModelScope.coroutineContext + job).launch { action(owner) }
    }

    private fun Exception.describe(fallback: String): String {
        if (this is CancellationException) throw this
        return (this as? IncidentFailure)?.messageForUser ?: fallback
    }
}
