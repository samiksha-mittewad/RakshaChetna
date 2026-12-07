package com.rakshachetna.app.sensors

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import com.rakshachetna.app.ai.detection.YamnetClassifier
import com.rakshachetna.app.ai.detection.OfflineSpeech
import com.rakshachetna.app.ai.detection.classifySpeech
import com.rakshachetna.app.ai.detection.speechStatus
import com.rakshachetna.app.ai.detection.YamnetInputSamples
import com.rakshachetna.app.domain.model.AcousticFeatures
import com.rakshachetna.app.domain.model.AcousticWindow
import com.rakshachetna.app.domain.model.DetectionAvailability
import com.rakshachetna.app.domain.model.DetectionDetail
import com.rakshachetna.app.domain.model.DetectionMethod
import com.rakshachetna.app.domain.model.DetectionOutcome
import com.rakshachetna.app.domain.model.DetectionResult
import com.rakshachetna.app.domain.model.DetectionType
import com.rakshachetna.app.domain.model.Reading
import com.rakshachetna.app.domain.model.Sample
import com.rakshachetna.app.domain.model.SensorStatus
import com.rakshachetna.app.domain.model.SignalSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.util.concurrent.Executors

internal sealed interface MicrophoneUpdate {
    data class Features(val reading: Reading<AcousticFeatures>) : MicrophoneUpdate
    data class Speech(val result: DetectionResult) : MicrophoneUpdate
    data class Detection(val sample: Sample<DetectionResult>) : MicrophoneUpdate
}

internal class AndroidMicrophoneSensor(private val context: Context) {
    private companion object {
        val captureLock = Mutex()
    }
    val available get() = context.packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)

    fun readings() = flow {
        captureLock.withLock {
            Executors.newSingleThreadExecutor().asCoroutineDispatcher().use { worker ->
                emitAll(capture().flowOn(worker))
            }
        }
    }

    @SuppressLint("MissingPermission") // Permission is checked before construction and during capture.
    private fun capture() = flow<MicrophoneUpdate> {
        if (!available) {
            emitFeatures(SensorStatus.Unavailable)
            return@flow
        }
        if (!OptionalSensor.Microphone.granted(context)) {
            emitFeatures(SensorStatus.PermissionRequired)
            return@flow
        }
        val format = AudioFormat.ENCODING_PCM_16BIT
        val channel = AudioFormat.CHANNEL_IN_MONO
        val sampleRate = 16_000
        val block = ShortArray(320)
        val waveform = FloatArray(YamnetInputSamples)
        var recorder: AudioRecord? = null
        var model: YamnetClassifier? = null
        var speech: OfflineSpeech? = null
        try {
            model = try {
                YamnetClassifier(context)
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                emitModelFailure()
                null
            } catch (_: LinkageError) {
                emitModelFailure()
                null
            }
            if (!OptionalSensor.Microphone.granted(context)) {
                emitFeatures(SensorStatus.PermissionRequired)
                return@flow
            }

            speech = try {
                OfflineSpeech(context)
            } catch (_: Exception) {
                null
            } catch (_: LinkageError) {
                null
            }
            if (speech == null) emit(MicrophoneUpdate.Speech(speechStatus(
                Instant.now(), SystemClock.elapsedRealtimeNanos(), DetectionAvailability.Unavailable)))
            if (!OptionalSensor.Microphone.granted(context)) {
                emitFeatures(SensorStatus.PermissionRequired)
                return@flow
            }
            val minimum = AudioRecord.getMinBufferSize(sampleRate, channel, format)
            check(minimum > 0)
            val input = AudioRecord(MediaRecorder.AudioSource.MIC, sampleRate, channel, format, maxOf(minimum, 8_000))
            recorder = input
            check(input.state == AudioRecord.STATE_INITIALIZED)
            input.startRecording()
            check(input.recordingState == AudioRecord.RECORDSTATE_RECORDING)
            emitFeatures(SensorStatus.Waiting)
            var window = AcousticWindow()
            var lastInput = SystemClock.elapsedRealtime()
            var written = 0
            while (true) {
                if (!OptionalSensor.Microphone.granted(context)) {
                    emitFeatures(SensorStatus.PermissionRequired)
                    break
                }
                if (Build.VERSION.SDK_INT >= 29 && input.activeRecordingConfiguration?.isClientSilenced == true) {
                    emitFeatures(SensorStatus.Disabled)
                    break
                }
                val classifier = model
                val readSize = if (classifier == null) block.size else minOf(block.size, waveform.size - written)
                val count = input.read(block, 0, readSize, AudioRecord.READ_NON_BLOCKING)
                check(count >= 0)
                if (count > 0) {
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastInput > 300) {
                        window = AcousticWindow()
                        speech?.reset()
                        waveform.fill(0f)
                        written = 0
                    }
                    lastInput = now
                    window.add(block, count)
                    if (classifier != null) {
                        for (index in 0 until count) {
                            waveform[written++] = block[index] / 32768f
                        }
                    }
                    try {
                        speech?.accept(block, count)?.let {
                            emit(MicrophoneUpdate.Speech(classifySpeech(it, Instant.now(), SystemClock.elapsedRealtimeNanos())))
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        runCatching { speech?.close() }
                        speech = null
                        emit(MicrophoneUpdate.Speech(speechStatus(
                            Instant.now(), SystemClock.elapsedRealtimeNanos(), DetectionAvailability.Unavailable)))
                    }
                    block.fill(0)
                    if (window.count >= 4_000) {
                        window.features()?.let { feature ->
                            val sample = Sample(feature, SystemClock.elapsedRealtimeNanos())
                            emit(MicrophoneUpdate.Features(Reading(SensorStatus.Receiving, sample)))
                        }
                        window = AcousticWindow()
                    }
                    if (classifier != null && written == waveform.size) {
                        val timestamp = SystemClock.elapsedRealtimeNanos()
                        val capturedAt = Instant.now()
                        try {
                            val score = classifier.classify(waveform)
                            val matches = score.score >= 0.40
                            val result = DetectionResult(
                                DetectionType.AcousticEvent, SignalSource.Microphone, DetectionMethod.MLModel,
                                DetectionAvailability.Available, capturedAt,
                                if (matches) "YAMNet tagged this window as ${score.label.lowercase()}."
                                else "No monitored label reached the display threshold.",
                                if (matches) DetectionOutcome.Detected else DetectionOutcome.NotDetected,
                                score.score,
                                observedAtNanos = timestamp,
                                detail = DetectionDetail.Acoustic(score.pattern, score.top)
                            )
                            emit(MicrophoneUpdate.Detection(Sample(result, timestamp)))
                        } catch (failure: CancellationException) {
                            throw failure
                        } catch (_: Exception) {
                            emitModelFailure()
                            runCatching { classifier.close() }
                            model = null
                        } finally {
                            waveform.fill(0f)
                            written = 0
                        }
                    }
                } else {
                    check(SystemClock.elapsedRealtime() - lastInput < 3_000)
                }
                delay(15)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: SecurityException) {
            emitFeatures(SensorStatus.PermissionRequired)
        } catch (_: RuntimeException) {
            emitFeatures(SensorStatus.Error)
        } finally {
            block.fill(0)
            waveform.fill(0f)
            recorder?.let { input ->
                runCatching { input.stop() }
                runCatching { input.release() }
            }
            runCatching { speech?.close() }
            runCatching { model?.close() }
        }
    }

    private suspend fun FlowCollector<MicrophoneUpdate>.emitFeatures(status: SensorStatus) =
        emit(MicrophoneUpdate.Features(Reading(status)))

    private suspend fun FlowCollector<MicrophoneUpdate>.emitModelFailure() {
        val result = DetectionResult(
            DetectionType.AcousticEvent, SignalSource.Microphone, DetectionMethod.MLModel,
            DetectionAvailability.Unavailable, Instant.now(),
            "YAMNet could not load or run on this device. Sound level measurements can still be shown."
        )
        val observedAt = SystemClock.elapsedRealtimeNanos()
        emit(MicrophoneUpdate.Detection(Sample(result.copy(observedAtNanos = observedAt), observedAt)))
    }
}
