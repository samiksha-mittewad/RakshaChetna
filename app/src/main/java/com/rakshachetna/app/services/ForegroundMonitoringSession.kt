package com.rakshachetna.app.services

import android.content.Context
import android.os.SystemClock
import com.rakshachetna.app.ai.detection.SensorDetectionPipeline
import com.rakshachetna.app.domain.model.AcousticFeatures
import com.rakshachetna.app.domain.model.DetectionResult
import com.rakshachetna.app.domain.model.Sample
import com.rakshachetna.app.domain.model.MotionSensor
import com.rakshachetna.app.domain.model.Reading
import com.rakshachetna.app.domain.model.SensorSnapshot
import com.rakshachetna.app.domain.model.SensorStatus
import com.rakshachetna.app.safetybrain.RiskFrame
import com.rakshachetna.app.safetybrain.RiskMonitor
import com.rakshachetna.app.sensors.AndroidDeviceContext
import com.rakshachetna.app.sensors.AndroidLocationSensor
import com.rakshachetna.app.sensors.AndroidMicrophoneSensor
import com.rakshachetna.app.sensors.AndroidMotionSensors
import com.rakshachetna.app.sensors.OptionalSensor
import com.rakshachetna.app.sensors.MicrophoneUpdate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Instant

internal enum class MonitoringStatus { Off, Listening }

// A future service can own the same collection contract. The foreground service owns the active implementation.
internal interface SensorMonitoring {
    val snapshots: StateFlow<SensorSnapshot>
    fun start()
    fun stop()
}

internal class ForegroundMonitoringSession(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onState: (MonitoringState) -> Unit
) : SensorMonitoring {
    private val motion = AndroidMotionSensors(context)
    private val location = AndroidLocationSensor(context)
    private val microphone = AndroidMicrophoneSensor(context)
    private val device = AndroidDeviceContext(context)
    private val detection = SensorDetectionPipeline()
    private val risk = RiskMonitor()
    val riskState = risk.state
    private var manualText: DetectionResult? = null
    val detections = detection.results
    private val status = MutableStateFlow(MonitoringStatus.Off)
    private val frames = MutableStateFlow(idleSnapshot())
    private val motionStatuses = MutableStateFlow(statuses(frames.value))
    val monitoring = status.asStateFlow()
    override val snapshots = frames.asStateFlow()
    val sensors = motionStatuses.asStateFlow()

    private var issue: String? = null

    fun report(message: String) {
        issue = message
        publish(forceDetection = true)
    }

    private var sessionJob: Job? = null
    private var audioJob: Job? = null
    private var locationEnabled = false
    private var microphoneEnabled = false
    private var audio: Reading<AcousticFeatures> = idleAudio()
    private var speechDetection: DetectionResult? = null
    private val diagnostics = com.rakshachetna.app.domain.model.DiagnosticTimeline()
    private var soundDetection: Sample<DetectionResult>? = null

    fun toggle() {
        if (status.value == MonitoringStatus.Listening) stop() else start()
    }

    override fun start() {
        if (sessionJob != null) return
        motion.start()
        device.start()
        status.value = MonitoringStatus.Listening
        sessionJob = scope.launch {
            while (isActive) {
                publish()
                delay(200)
            }
        }
    }

    fun setManualText(result: DetectionResult?) { manualText = result }

    fun setLocation(enabled: Boolean) {
        if (status.value != MonitoringStatus.Listening) return
        issue = null
        locationEnabled = enabled && OptionalSensor.Location.granted(context)
        location.reconcile(locationEnabled)
        publish(forceDetection = true)
    }

    fun setMicrophone(enabled: Boolean) {
        if (status.value != MonitoringStatus.Listening) return
        issue = null
        audioJob?.cancel()
        microphoneEnabled = enabled && OptionalSensor.Microphone.granted(context)
        soundDetection = null
        speechDetection = null
        audio = if (microphoneEnabled) Reading(SensorStatus.Waiting) else idleAudio()
        if (microphoneEnabled) {
            audioJob = scope.launch {
                microphone.readings().collect { update ->
                    when (update) {
                        is MicrophoneUpdate.Features -> {
                            audio = update.reading
                            if (audio.status in setOf(SensorStatus.PermissionRequired, SensorStatus.Disabled,
                                    SensorStatus.Error, SensorStatus.Unavailable)) microphoneEnabled = false
                        }
                        is MicrophoneUpdate.Detection -> soundDetection = update.sample
                        is MicrophoneUpdate.Speech -> speechDetection = update.result
                    }
                }
            }
        }
        publish(forceDetection = true)
    }

    override fun stop() {
        sessionJob?.cancel()
        sessionJob = null
        audioJob?.cancel()
        audioJob = null
        motion.stop()
        location.stop()
        device.stop()
        locationEnabled = false
        microphoneEnabled = false
        audio = idleAudio()
        soundDetection = null
        speechDetection = null
        manualText = null
        issue = null
        diagnostics.clear()
        detection.reset()
        risk.stop(Instant.now())
        frames.value = idleSnapshot()
        motionStatuses.value = statuses(frames.value)
        status.value = MonitoringStatus.Off
    }

    private fun publish(forceDetection: Boolean = false) {
        val prior = frames.value
        val clock = SystemClock.elapsedRealtimeNanos()
        val deviceSample = prior.device?.takeIf { it.ageMillis(clock)?.let { age -> age < 2_000 } == true }
            ?: device.sample(clock).also { if (locationEnabled) location.reconcile(true) }
        if (locationEnabled && !OptionalSensor.Location.granted(context)) {
            location.reconcile(true)
            locationEnabled = false
        }
        if (microphoneEnabled && !OptionalSensor.Microphone.granted(context)) {
            audioJob?.cancel()
            microphoneEnabled = false
            audio = Reading(SensorStatus.PermissionRequired)
            soundDetection = null
        speechDetection = null
        }
        val now = SystemClock.elapsedRealtimeNanos()
        val motionFrame = motion.readings().mapValues { (_, latest) -> latest.synchronizedAt(now, 1_500) }
        val history = motionFrame.mapValues { (sensor, latest) ->
            val kept = prior.history[sensor].orEmpty().filter { it.ageMillis(now)?.let { age -> age <= 10_000 } == true }
            val sample = latest.sample
            if (latest.status == SensorStatus.Receiving && sample != null &&
                sample.elapsedNanos > (kept.lastOrNull()?.elapsedNanos ?: 0)
            ) (kept + sample).takeLast(60) else kept
        }
        val timestamp = Instant.now()
        val frame = SensorSnapshot(
            capturedAt = timestamp,
            elapsedNanos = now,
            motion = motionFrame,
            history = history,
            location = location.reading.synchronizedAt(now, 12_000),
            microphone = audio.synchronizedAt(now, 2_000),
            device = deviceSample,
            locationEnabled = locationEnabled,
            microphoneEnabled = microphoneEnabled
        )
        frames.value = frame
        motionStatuses.value = statuses(frame)
        detection.update(frame, motion.analysisSamples(), soundDetection, forceDetection)
        val speech = speechDetection?.takeIf { microphoneEnabled } ?: com.rakshachetna.app.ai.detection.speechStatus(
            timestamp, now, if (microphoneEnabled) com.rakshachetna.app.domain.model.DetectionAvailability.Waiting
            else com.rakshachetna.app.domain.model.DetectionAvailability.Inactive
        )
        val live = detection.results.value + speech
        val evidence = live + listOfNotNull(manualText)
        risk.update(RiskFrame(timestamp, now, evidence))
        val assessment = riskState.value.assessment
        val matches = live.filter { it.outcome == com.rakshachetna.app.domain.model.DetectionOutcome.Detected }
            .joinToString { it.type.title }
        val factors = assessment.contributingSignals.joinToString { it.explanation }
        val timeline = diagnostics.observe(timestamp,
            "${assessment.level.label} · ${assessment.index ?: "—"} · ${matches.ifEmpty { "No active matches" }} · ${factors.ifEmpty { assessment.explanation }}")
        onState(MonitoringState(status.value, frame, live, riskState.value, issue, timeline))
    }

    private fun idleAudio(): Reading<AcousticFeatures> =
        Reading(if (microphone.available) SensorStatus.Ready else SensorStatus.Unavailable)

    private fun idleSnapshot(): SensorSnapshot {
        location.reconcile(false)
        return SensorSnapshot(motion = motion.readings(), location = location.reading, microphone = idleAudio())
    }

    private fun statuses(snapshot: SensorSnapshot): Map<MotionSensor, SensorStatus> =
        snapshot.motion.mapValues { it.value.status }
}
